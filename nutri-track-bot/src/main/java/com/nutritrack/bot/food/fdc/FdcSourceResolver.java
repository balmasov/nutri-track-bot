package com.nutritrack.bot.food.fdc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;

/**
 * Turns an import location into a local file: local paths are used as they are, http(s) URLs are
 * downloaded once into the cache directory (file name = last URL segment; FDC release file names
 * carry the release date, so a new release is a new file).
 */
public final class FdcSourceResolver {

    private static final Logger logger = LoggerFactory.getLogger(FdcSourceResolver.class);

    public static final String USER_AGENT = "NutriTrackBot-importer/1.0";

    private final Path cacheDir;
    private final HttpClient http;

    public FdcSourceResolver(Path cacheDir) {
        this.cacheDir = cacheDir;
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
        if (!isUrl(location)) {
            Path path = Path.of(location);
            if (!Files.exists(path)) {
                throw new IOException("Import source not found: " + location);
            }
            return path;
        }
        URI uri = URI.create(location);
        String name = Path.of(uri.getPath()).getFileName().toString();
        Files.createDirectories(cacheDir);
        Path target = cacheDir.resolve(name);
        if (Files.exists(target) && Files.size(target) > 0) {
            logger.info("Using cached {}", target);
            return target;
        }
        Path partial = cacheDir.resolve(name + ".part");
        logger.info("Downloading {} to {}", location, target);
        HttpRequest request = HttpRequest.newBuilder(uri).header("User-Agent", USER_AGENT).GET().build();
        try {
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                response.body().close();
                throw new IOException("Download of " + location + " failed: HTTP " + response.statusCode());
            }
            try (InputStream in = response.body()) {
                Files.copy(in, partial, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Download interrupted: " + location, e);
        }
        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        logger.info("Downloaded {} ({} MB)", target, Files.size(target) / (1024 * 1024));
        return target;
    }
}
