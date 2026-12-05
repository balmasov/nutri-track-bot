package com.nutritrack.bot.food.off;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.food.fdc.FdcSourceResolver;
import com.nutritrack.bot.food.model.OffProduct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Loads the Open Food Facts JSONL dump (one product per line, optionally gzipped; streamed, never
 * stored) into {@code off_product}: only products with a barcode and energy that are sold in the US
 * ({@code countries_tags} contains {@code en:united-states}) or were looked up by our users.
 */
@Component
public class OffDumpImporter {

    private static final Logger logger = LoggerFactory.getLogger(OffDumpImporter.class);
    private static final int BATCH = 1000;

    private final OffProductRepository repository;
    private final OffProperties properties;
    private final ObjectMapper mapper = new ObjectMapper();

    public OffDumpImporter(OffProductRepository repository, OffProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    public record Report(long lines, long kept, long invalid, int removed) {
    }

    public Report importFrom(String location) {
        logger.info("Importing Open Food Facts dump from {}", location);
        java.time.OffsetDateTime start = repository.databaseNow();
        try (InputStream raw = open(location);
             InputStream in = location.endsWith(".gz") ? new GZIPInputStream(raw, 1 << 16) : raw) {
            Report read = importLines(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16));
            // The dump is complete: rows of earlier dumps that are gone (or now rejected) are removed.
            int removed = repository.deleteDumpRowsBefore(start);
            Report report = new Report(read.lines(), read.kept(), read.invalid(), removed);
            logger.info("Open Food Facts: {} lines, {} products kept, {} unreadable, {} old rows removed",
                    report.lines(), report.kept(), report.invalid(), report.removed());
            return report;
        } catch (IOException e) {
            throw new UncheckedIOException("Open Food Facts import from " + location + " failed", e);
        }
    }

    Report importLines(BufferedReader reader) throws IOException {
        Set<String> requested = repository.requestedBarcodes();
        List<OffProduct> batch = new ArrayList<>(BATCH);
        long lines = 0;
        long kept = 0;
        long invalid = 0;
        String line;
        while ((line = reader.readLine()) != null) {
            lines++;
            // Cheap pre-filter: most of the dump is not US; parse only candidates.
            if (requested.isEmpty() && !line.contains(OffProductParser.US_TAG)) {
                continue;
            }
            JsonNode node;
            try {
                node = mapper.readTree(line);
            } catch (IOException e) {
                invalid++;
                continue;
            }
            var product = OffProductParser.parse(node, "dump");
            if (product.isEmpty()) {
                continue;
            }
            if (!OffProductParser.soldInUs(product.get()) && !requested.contains(product.get().code())) {
                continue;
            }
            batch.add(product.get());
            kept++;
            if (batch.size() >= BATCH) {
                repository.upsert(batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            repository.upsert(batch);
        }
        return new Report(lines, kept, invalid, 0);
    }

    private InputStream open(String location) throws IOException {
        if (!FdcSourceResolver.isUrl(location)) {
            return Files.newInputStream(Path.of(location));
        }
        HttpClient http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(ProxySelector.getDefault())
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(location))
                .header("User-Agent", properties.userAgent())
                .GET().build();
        try {
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                response.body().close();
                throw new IOException("Download of " + location + " failed: HTTP " + response.statusCode());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while opening " + location, e);
        }
    }
}
