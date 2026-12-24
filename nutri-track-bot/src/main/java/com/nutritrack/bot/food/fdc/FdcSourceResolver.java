package com.nutritrack.bot.food.fdc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * Turns an import location into a local file: local paths are used as they are, http(s) URLs are
 * downloaded once into the cache directory (file name = last URL segment; FDC release file names
 * carry the release date, so a new release is a new file).
 */
public final class FdcSourceResolver {

    private static final Logger logger = LoggerFactory.getLogger(FdcSourceResolver.class);

    public static final String USER_AGENT = "NutriTrackBot-importer/1.0";

    /** A download that brings no byte for this long has failed; without a limit it would hold up the refresh for ever. */
    private static final Duration SILENCE = Duration.ofMinutes(2);

    private final Path cacheDir;
    private final Duration silence;
    private final HttpClient http;

    public FdcSourceResolver(Path cacheDir) {
        this(cacheDir, SILENCE);
    }

    FdcSourceResolver(Path cacheDir, Duration silence) {
        this.cacheDir = cacheDir;
        this.silence = silence;
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(ProxySelector.getDefault())
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    public static boolean isUrl(String location) {
        return location.startsWith("http://") || location.startsWith("https://");
    }

    public Path resolve(String location) throws IOException {
        return fetch(location, false).file();
    }

    /**
     * What a download is: the local file and what the server said about the copy it actually sent.
     * <p>
     * The server's answer to an earlier HEAD request is not trusted for this: fdc.nal.usda.gov sits behind a
     * load balancer whose servers can hold different copies of a release under the same name (seen 2026-12: a HEAD
     * announced 1 127 612 bytes, the GET then sent the 4 209 875-byte file), so only the GET's own headers describe
     * the bytes on disk.
     *
     * @param file         the downloaded (or cached, or local) file
     * @param etag         the GET's ETag, or null (cached and local files, servers without ETags)
     * @param size         bytes of the file on disk
     * @param lastModified the GET's Last-Modified, or null
     * @param downloaded   false when a cached or local file was used
     */
    public record Download(Path file, String etag, long size, Instant lastModified, boolean downloaded) {
    }

    /**
     * Turns a location into a local file. A URL is downloaded into the cache directory, or a cached file of that
     * name is used. The bytes are checked against the GET's own {@code Content-Length} (a cut-off transfer is
     * refused) unless the server encoded the body; whether they are a usable release is for the caller to verify.
     *
     * @param forceDownload download even when a cached file with this name exists (the source's file
     *                      changed under the same name)
     */
    public Download fetch(String location, boolean forceDownload) throws IOException {
        if (!isUrl(location)) {
            Path path = Path.of(location);
            if (!Files.exists(path)) {
                throw new IOException("Import source not found: " + location);
            }
            return new Download(path, null, Files.isDirectory(path) ? 0 : Files.size(path), null, false);
        }
        URI uri = URI.create(location);
        String name = Path.of(uri.getPath()).getFileName().toString();
        Files.createDirectories(cacheDir);
        Path target = cacheDir.resolve(name);
        if (!forceDownload && Files.exists(target) && Files.size(target) > 0) {
            logger.info("Using cached {}", target);
            return new Download(target, null, Files.size(target), null, false);
        }
        Path partial = cacheDir.resolve(name + ".part");
        logger.info("Downloading {} to {}", location, target);
        // identity: the release is already a zip, and Content-Length then counts the bytes that end up on disk
        HttpRequest request = HttpRequest.newBuilder(uri)
                .header("User-Agent", USER_AGENT)
                .header("Accept-Encoding", "identity")
                .timeout(silence) // until the headers; the body has its own limit below
                .GET().build();
        HttpHeaders headers;
        try {
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                response.body().close();
                throw new IOException("Download of " + location + " failed: HTTP " + response.statusCode());
            }
            headers = response.headers();
            String encoding = headers.firstValue("Content-Encoding").map(value -> value.strip().toLowerCase(Locale.ROOT))
                    .filter(value -> !value.isEmpty() && !value.equals("identity")).orElse(null);
            try (InputStream in = decoded(new NotSilent(response.body(), silence), encoding, location)) {
                Files.copy(in, partial, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                Files.deleteIfExists(partial);
                throw new IOException("Download of " + location + " broke off: " + e.getMessage(), e);
            }
            OptionalLong announced = headers.firstValueAsLong("Content-Length");
            long got = Files.size(partial);
            if (encoding == null && announced.isPresent() && announced.getAsLong() != got) {
                Files.deleteIfExists(partial);
                throw new IOException("Download of " + location + " is incomplete: " + got + " of "
                        + announced.getAsLong() + " bytes");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Files.deleteIfExists(partial);
            throw new IOException("Download interrupted: " + location, e);
        }
        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        long size = Files.size(target);
        logger.info("Downloaded {} ({} bytes)", target, size);
        return new Download(target,
                headers.firstValue("ETag").map(String::strip).filter(tag -> !tag.isEmpty()).orElse(null),
                size, headers.firstValue("Last-Modified").map(FdcSourceResolver::httpDate).orElse(null), true);
    }

    /** A response body that is closed, and so fails, when nothing arrives for too long: HttpClient has no limit for that. */
    private static final class NotSilent extends FilterInputStream {
        private final Duration silence;
        private final Thread watcher;
        private volatile long lastRead = System.nanoTime();
        private volatile boolean silent;

        NotSilent(InputStream body, Duration silence) {
            super(body);
            this.silence = silence;
            this.watcher = Thread.ofVirtual().name("fdc-download-watcher").start(this::watch);
        }

        private void watch() {
            try {
                long left;
                while ((left = silence.toNanos() - (System.nanoTime() - lastRead)) > 0) {
                    Thread.sleep(Duration.ofNanos(left));
                }
                silent = true;
                in.close();
            } catch (InterruptedException | IOException e) {
                // interrupted: the download ended first
            }
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            try {
                int count = in.read(buffer, offset, length);
                if (silent) {
                    throw new IOException("closed");
                }
                lastRead = System.nanoTime();
                return count;
            } catch (IOException e) {
                throw silent ? new IOException("nothing arrived for " + silence.toSeconds() + " s", e) : e;
            }
        }

        @Override
        public void close() throws IOException {
            watcher.interrupt();
            super.close();
        }
    }

    /** A body the server encoded although identity was asked for (some proxies do): decoded to the file itself. */
    private static InputStream decoded(InputStream body, String encoding, String location) throws IOException {
        if (encoding == null) {
            return body;
        }
        return switch (encoding) {
            case "gzip", "x-gzip" -> new GZIPInputStream(body, 1 << 16);
            case "deflate" -> new InflaterInputStream(body);
            default -> {
                body.close();
                throw new IOException("Download of " + location + " came with the unsupported Content-Encoding " + encoding);
            }
        };
    }

    /** An HTTP date, or null when it cannot be read. */
    public static Instant httpDate(String value) {
        try {
            return ZonedDateTime.parse(value.strip(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * After a release was imported: removes the cached downloads of earlier releases of the same dataset
     * (a Branded zip is about 0.5 GB). Files that are not FDC release downloads are left alone.
     */
    public void deleteOlderReleases(Path imported) {
        FdcReleaseName kept = FdcReleaseName.parse(imported.getFileName().toString()).orElse(null);
        if (kept == null || !imported.toAbsolutePath().startsWith(cacheDir.toAbsolutePath())) {
            return;
        }
        try (var files = Files.list(cacheDir)) {
            for (Path file : files.toList()) {
                FdcReleaseName other = FdcReleaseName.parse(file.getFileName().toString()).orElse(null);
                if (other != null && other.dataset() == kept.dataset() && !file.getFileName().equals(imported.getFileName())
                        && file.getFileName().toString().endsWith(".zip")) {
                    Files.deleteIfExists(file);
                    logger.info("Removed the cached earlier release {}", file);
                }
            }
        } catch (IOException e) {
            logger.warn("Could not clean the import cache {}: {}", cacheDir, e.getMessage());
        }
    }
}
