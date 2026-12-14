package com.nutritrack.bot.food.refresh;

import com.nutritrack.bot.food.fdc.FdcSourceResolver;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Stream;

/**
 * Asks a source about its file without downloading it: an HTTP HEAD request for a URL (ETag,
 * Content-Length, Last-Modified), the file system for a path (a directory counts as the sum of its files).
 * <p>
 * The answer is a hint for change detection only: the server that answers the HEAD can hold another copy of the
 * file than the one that later answers the GET (see {@link FdcSourceResolver.Download}).
 */
public class SourceProbe {

    private final String userAgent;
    private final Duration timeout;
    private final HttpClient http;

    public SourceProbe(String userAgent, Duration timeout) {
        this.userAgent = userAgent;
        this.timeout = timeout;
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(ProxySelector.getDefault())
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    /** @throws IOException when the source is not there or does not answer */
    public SourceState probe(String location) throws IOException {
        String fileName = SourceState.fileNameOf(location);
        if (!FdcSourceResolver.isUrl(location)) {
            return local(location, fileName);
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(location))
                .header("User-Agent", userAgent)
                .header("Accept-Encoding", "identity")
                .timeout(timeout)
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .build();
        try {
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() != 200) {
                throw new IOException(location + " answered HTTP " + response.statusCode());
            }
            HttpHeaders headers = response.headers();
            // The length of an encoded body is not the file's size.
            boolean encoded = headers.firstValue("Content-Encoding").map(String::strip)
                    .filter(value -> !value.isEmpty() && !value.equalsIgnoreCase("identity")).isPresent();
            return new SourceState(location, fileName,
                    headers.firstValue("ETag").map(String::strip).filter(tag -> !tag.isEmpty()).orElse(null),
                    encoded ? null : headers.firstValueAsLong("Content-Length").stream().boxed().findFirst().orElse(null),
                    headers.firstValue("Last-Modified").map(FdcSourceResolver::httpDate).orElse(null));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while asking " + location, e);
        }
    }

    private static SourceState local(String location, String fileName) throws IOException {
        Path path = Path.of(location);
        if (!Files.exists(path)) {
            throw new IOException("Source not found: " + location);
        }
        if (!Files.isDirectory(path)) {
            return new SourceState(location, fileName, null, Files.size(path), modified(path));
        }
        long size = 0;
        Instant newest = null;
        try (Stream<Path> walk = Files.walk(path, 3)) {
            List<Path> files = walk.filter(Files::isRegularFile).toList();
            for (Path file : files) {
                size += Files.size(file);
                Instant modified = modified(file);
                if (newest == null || modified.isAfter(newest)) {
                    newest = modified;
                }
            }
        }
        return new SourceState(location, fileName, null, size, newest);
    }

    /** Milliseconds: what a TIMESTAMPTZ column keeps reliably, so a stored value compares equal later. */
    private static Instant modified(Path file) throws IOException {
        return Files.getLastModifiedTime(file).toInstant().truncatedTo(ChronoUnit.MILLIS);
    }
}
