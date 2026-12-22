package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.off.OffLiveClient;
import com.nutritrack.bot.food.off.OffProductRepository;
import com.nutritrack.bot.food.off.OffProperties;
import com.nutritrack.bot.food.search.BarcodeLookupService.NotFound;
import com.nutritrack.bot.food.search.BarcodeLookupService.NotFound.Reason;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * What somebody scans never gets into the log, however the live lookup ends (the privacy policy says so). The other log
 * test, {@code AppApiIT}, runs without the live lookup.
 */
@ExtendWith(OutputCaptureExtension.class)
class BarcodeLookupLogTest {

    private static final String GTIN = "4006381333931";

    private HttpServer openFoodFacts;
    private volatile int status = 404;
    private volatile String body = "{}";

    @BeforeEach
    void start() throws IOException {
        openFoodFacts = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        openFoodFacts.createContext("/", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        openFoodFacts.start();
    }

    @AfterEach
    void stop() {
        openFoodFacts.stop(0);
    }

    private BarcodeLookupService service(int perMinute) {
        OffProperties properties = new OffProperties("test", null, null, new OffProperties.Live(true,
                "http://127.0.0.1:" + openFoodFacts.getAddress().getPort(), perMinute, null, Duration.ofSeconds(2)));
        return new BarcodeLookupService(mock(FoodRepository.class), mock(OffProductRepository.class),
                new OffLiveClient(properties), properties, mock(JdbcTemplate.class));
    }

    private static Reason lookup(BarcodeLookupService service) {
        return ((NotFound) service.lookupGtin(null, GTIN)).reason();
    }

    @Test
    void noOutcomeOfALiveLookupLogsTheBarcode(CapturedOutput output) {
        BarcodeLookupService service = service(3);

        assertThat(lookup(service)).isEqualTo(Reason.NOT_KNOWN);
        status = 503;
        assertThat(lookup(service)).isEqualTo(Reason.LIVE_UNAVAILABLE);
        status = 200;
        body = "{\"code\":\"" + GTIN + "\", broken";
        assertThat(lookup(service)).isEqualTo(Reason.LIVE_UNAVAILABLE);
        assertThat(lookup(service)).as("over the budget").isEqualTo(Reason.LIVE_UNAVAILABLE);

        openFoodFacts.stop(0);
        assertThat(lookup(service(3))).as("no connection").isEqualTo(Reason.LIVE_UNAVAILABLE);

        assertThat(output.getAll()).contains("Open Food Facts live lookup", "returned HTTP 503", "budget used up")
                .doesNotContain(GTIN.substring(0, 12));
    }
}
