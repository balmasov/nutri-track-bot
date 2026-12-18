package com.nutritrack.bot.appapi.relay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.support.MutableClock;
import com.nutritrack.bot.support.TestTelegramConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security review of #52: one client flooding the relay from one address stops at the limits that protect the
 * database the relay shares with the bot: new devices per address per day, bytes per sender per day, bytes a sender
 * has waiting, bytes in all mailboxes together. Small limits are configured so they can be reached; the per-minute budgets are generous here
 * so that only the limits under test answer.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bot.mode=none", "off.live.enabled=false", "scheduler.enabled=false",
        "app-api.relay.mailbox-max-messages=1000", "app-api.relay.mailbox-max-size=1MB",
        "app-api.relay.max-total-size=20KB", "app-api.relay.sender-daily-size=10KB",
        "app-api.relay.sender-waiting-size=6KB",
        "app-api.relay.rate-limit.registrations-per-day=3",
        "app-api.relay.rate-limit.public-per-minute=600", "app-api.relay.rate-limit.public-burst=200",
        "app-api.relay.rate-limit.device-per-minute=600", "app-api.relay.rate-limit.device-burst=200"})
@Import({TestTelegramConfig.class, RelayLimitsIT.Clocks.class})
class RelayLimitsIT {

    private static final String BASE = "/api/app/v1/relay";
    private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
    private static final ObjectMapper JSON = new ObjectMapper();
    /** 1 KiB of padded ciphertext plus the nonce and MAC: the smallest real envelope. */
    private static final int ENVELOPE = 1064;

    @TestConfiguration(proxyBeanMethods = false)
    static class Clocks {
        @Bean
        @Primary
        MutableClock relayLimitsClock() {
            return new MutableClock(START);
        }
    }

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @LocalServerPort
    private int port;
    @Autowired
    private MutableClock clock;
    @Autowired
    private JdbcTemplate jdbc;

    private final HttpClient httpClient = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    record Response(int status, String body, java.net.http.HttpHeaders headers) {
        JsonNode json() {
            try {
                return JSON.readTree(body);
            } catch (Exception e) {
                throw new AssertionError("not JSON: " + body, e);
            }
        }
    }

    record Phone(TestDevice device, String token) {
        String id() {
            return device.id();
        }
    }

    @BeforeEach
    void reset() {
        clock.set(START);
        jdbc.update("DELETE FROM nutri_bot.relay_device"); // cascades to everything else of the relay
        assertThat(jdbc.queryForObject("SELECT total_bytes FROM nutri_bot.relay_usage", Long.class)).isZero();
    }

    @Test
    void oneAddressRegistersAtMostItsDevicesOfTheDay() {
        String flooder = "203.0.113.50";
        List<TestDevice> made = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            TestDevice device = new TestDevice();
            assertThat(register(device, flooder).status()).as("device " + i).isEqualTo(201);
            made.add(device);
        }
        for (int i = 0; i < 20; i++) {
            Response refused = register(new TestDevice(), flooder);
            assertThat(refused.status()).isEqualTo(429);
            assertThat(refused.body()).isEqualTo("{\"error\":\"rate_limited\"}");
            // three a day: the next one in 8 hours
            assertThat(Long.parseLong(refused.headers().firstValue("Retry-After").orElseThrow())).isBetween(1L, 8 * 3600L);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.relay_device", Integer.class)).isEqualTo(3);
        // a known device registering again (every app login renews it) costs nothing
        assertThat(register(made.get(0), flooder).status()).isEqualTo(200);
        // another address is not affected; an IPv6 address counts by its /64
        assertThat(register(new TestDevice(), "203.0.113.51").status()).isEqualTo(201);
        for (int i = 0; i < 3; i++) {
            assertThat(register(new TestDevice(), "2001:db8:1:2::" + (i + 1)).status()).isEqualTo(201);
        }
        assertThat(register(new TestDevice(), "2001:db8:1:2::ffff").status()).isEqualTo(429);
    }

    @Test
    void oneSenderHasAtMostItsBytesWaiting() {
        Phone sender = phone("203.0.113.80");
        Phone recipient = phone("203.0.113.81");
        Phone otherRecipient = phone("203.0.113.82");

        // 6 KiB waiting: five envelopes of 1064 bytes fit, the sixth does not, to any recipient
        List<String> errors = sendMany(sender, recipient.id(), 7);
        assertThat(errors.subList(0, 5)).containsOnlyNulls();
        assertThat(errors.subList(5, 7)).containsOnly(RelayService.SENDER_FULL);
        assertThat(sendMany(sender, otherRecipient.id(), 1)).containsOnly(RelayService.SENDER_FULL);
        assertThat(messages(recipient.id())).isEqualTo(5);
        // ... another sender is not affected
        assertThat(sendMany(phone("203.0.113.83"), recipient.id(), 1)).containsOnlyNulls();
        // once the recipient acks, the sender may send again
        ackAll(recipient);
        assertThat(sendMany(sender, otherRecipient.id(), 3)).containsOnlyNulls();
    }

    @Test
    void oneSenderStoresAtMostItsBytesOfTheDay() {
        Phone sender = phone("203.0.113.60");
        Phone recipient = phone("203.0.113.61");

        // 10 KiB a day: nine envelopes of 1064 bytes; with at most five waiting at a time (6 KiB)
        assertThat(sendMany(sender, recipient.id(), 5)).containsOnlyNulls();
        ackAll(recipient);
        List<String> errors = sendMany(sender, recipient.id(), 8);
        assertThat(errors.subList(0, 4)).containsOnlyNulls();
        assertThat(errors.subList(4, 8)).containsOnly(RelayService.DAILY_QUOTA);
        assertThat(messages(recipient.id())).isEqualTo(4);
        // acking does not give the day's bytes back
        ackAll(recipient);
        assertThat(sendMany(sender, recipient.id(), 1)).containsOnly(RelayService.DAILY_QUOTA);
        // ... another sender is not affected
        Phone other = phone("203.0.113.62");
        assertThat(sendMany(other, recipient.id(), 1)).containsOnlyNulls();

        // the next day (UTC) it starts again
        clock.set(START.plus(Duration.ofDays(1)));
        Phone senderNextDay = new Phone(sender.device(), login(sender.device(), "203.0.113.60"));
        assertThat(sendMany(senderNextDay, recipient.id(), 1)).containsOnlyNulls();
    }

    @Test
    void allMailboxesTogetherHoldAtMostTheRelayCap() {
        // a flood from one address over two days: its three devices of each day, each sending all it may
        String flooder = "203.0.113.70";
        Phone victimOfTheFlood = phone("203.0.113.71");
        int stored = 0;
        List<String> refusals = new ArrayList<>();
        for (int day = 0; day < 2; day++) {
            clock.set(START.plus(Duration.ofDays(day)));
            for (int i = 0; i < 3; i++) {
                for (String error : sendMany(phone(flooder), victimOfTheFlood.id(), 7)) {
                    if (error == null) {
                        stored++;
                    } else {
                        refusals.add(error);
                    }
                }
            }
        }
        // 20 KiB in all: 19 envelopes (5 waiting for each of the first three senders, 4 of the fourth), then relay_full
        assertThat(stored).isEqualTo(19);
        assertThat(refusals).contains(RelayService.RELAY_FULL).contains(RelayService.SENDER_FULL);
        long total = jdbc.queryForObject("SELECT total_bytes FROM nutri_bot.relay_usage", Long.class);
        assertThat(total).isEqualTo(19L * ENVELOPE).isLessThanOrEqualTo(20 * 1024);
        assertThat(total).isEqualTo(jdbc.queryForObject("SELECT sum(size) FROM nutri_bot.relay_message", Long.class));

        // anyone else is refused too while it is full ...
        Phone someone = phone("203.0.113.72");
        assertThat(sendMany(someone, victimOfTheFlood.id(), 1)).containsOnly(RelayService.RELAY_FULL);
        // ... and can send again once messages are acked (the count follows the deletes)
        victimOfTheFlood = new Phone(victimOfTheFlood.device(), login(victimOfTheFlood.device(), "203.0.113.71"));
        ackAll(victimOfTheFlood);
        assertThat(jdbc.queryForObject("SELECT total_bytes FROM nutri_bot.relay_usage", Long.class)).isZero();
        assertThat(sendMany(someone, victimOfTheFlood.id(), 1)).containsOnlyNulls();
    }

    // ---- helpers ------------------------------------------------------------------------------------

    private Phone phone(String client) {
        TestDevice device = new TestDevice();
        Response registered = register(device, client);
        assertThat(registered.status()).as(registered.body()).isEqualTo(201);
        return new Phone(device, login(device, client));
    }

    private Response register(TestDevice device, String client) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("deviceId", device.id());
        request.put("signKey", device.signKeyB64());
        request.put("boxKey", device.boxKeyB64());
        request.put("sig", device.registerSig());
        return post("/devices", null, request, client);
    }

    private String login(TestDevice device, String client) {
        String nonce = post("/auth/challenge", null, Map.of("deviceId", device.id()), client).json().get("nonce").asText();
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("deviceId", device.id());
        request.put("nonce", nonce);
        request.put("installationId", device.installation());
        request.put("sig", device.authSig(nonce, device.installation(), false));
        Response token = post("/auth/token", null, request, client);
        assertThat(token.status()).as(token.body()).isEqualTo(200);
        return token.json().get("token").asText();
    }

    /** Sends {@code count} envelopes one request each; the per-item error of each, null when stored. */
    private List<String> sendMany(Phone from, String to, int count) {
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Map<String, Object> message = Map.of("to", to, "body", RelayCrypto.b64(RelayCrypto.randomBytes(ENVELOPE)));
            Response response = post("/messages", from.token(), Map.of("messages", List.of(message)), "198.18.0.1");
            assertThat(response.status()).as(response.body()).isEqualTo(200);
            JsonNode result = response.json().get("results").get(0);
            errors.add(result.has("error") ? result.get("error").asText() : null);
        }
        return errors;
    }

    private void ackAll(Phone phone) {
        List<Long> ids = new ArrayList<>();
        Response page;
        long after = 0;
        do {
            page = get("/messages?after=" + after, phone.token());
            page.json().get("messages").forEach(m -> ids.add(m.get("id").asLong()));
            if (!ids.isEmpty()) {
                after = ids.get(ids.size() - 1);
            }
        } while (page.json().get("more").asBoolean());
        assertThat(post("/messages/ack", phone.token(), Map.of("ids", ids), "198.18.0.1").status()).isEqualTo(200);
    }

    private int messages(String recipient) {
        return jdbc.queryForObject("SELECT count(*) FROM nutri_bot.relay_message WHERE recipient = ?", Integer.class, recipient);
    }

    private Response get(String path, String token) {
        return send(request(path, token, "198.18.0.1").GET().build());
    }

    private Response post(String path, String token, Object body, String client) {
        try {
            HttpRequest.BodyPublisher publisher = HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body));
            return send(request(path, token, client).header("Content-Type", "application/json").POST(publisher).build());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpRequest.Builder request(String path, String token, String client) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + BASE + path))
                .header("X-Forwarded-For", client);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder;
    }

    private Response send(HttpRequest request) {
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Response(response.statusCode(), response.body(), response.headers());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
