package com.nutritrack.bot.food.off;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.food.model.OffProduct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Optional;

/**
 * Last-resort single-product lookup on the Open Food Facts API, for a barcode that is neither in FDC
 * Branded nor in the dump. Rate limited ({@code off.live.max-per-minute}, default 10/min).
 */
@Component
public class OffLiveClient {

    private static final Logger logger = LoggerFactory.getLogger(OffLiveClient.class);
    private static final String FIELDS = "code,product_name,product_name_en,brands,nutriments,serving_size,"
            + "serving_quantity,product_quantity,product_quantity_unit,countries_tags,last_modified_t";

    private final OffProperties properties;
    private final SlidingWindowRateLimiter limiter;
    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();

    public OffLiveClient(OffProperties properties) {
        this.properties = properties;
        this.limiter = new SlidingWindowRateLimiter(properties.live().maxPerMinute(), java.time.Duration.ofMinutes(1));
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(ProxySelector.getDefault())
                .connectTimeout(properties.live().timeout())
                .build();
    }

    public boolean enabled() {
        return properties.live().enabled();
    }

    /** False when the per-minute budget is used up. */
    public boolean tryAcquire() {
        return limiter.tryAcquire();
    }

    /**
     * @return the product, or empty if OFF does not know it (or has no energy for it)
     * @throws IOException on network/HTTP errors
     */
    public Optional<OffProduct> fetch(String code) throws IOException {
        URI uri = URI.create(properties.live().baseUrl() + "/api/v2/product/" + code + ".json?fields=" + FIELDS);
        HttpRequest request = HttpRequest.newBuilder(uri)
                .header("User-Agent", properties.userAgent())
                .timeout(properties.live().timeout())
                .GET().build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) {
                return Optional.empty();
            }
            if (response.statusCode() != 200) {
                throw new IOException("Open Food Facts API returned HTTP " + response.statusCode());
            }
            JsonNode body = mapper.readTree(response.body());
            if (body.path("status").asInt(0) != 1) {
                return Optional.empty();
            }
            return OffProductParser.parse(body.path("product"), "api");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        } finally {
            // Without the barcode: what somebody scans does not belong in a log (README "Privacy").
            logger.info("Open Food Facts live lookup");
        }
    }
}
