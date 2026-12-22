package com.nutritrack.bot.appapi.relay;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.nutritrack.bot.support.MutableClock;
import com.nutritrack.bot.support.TestTelegramConfig;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.yaml.snakeyaml.Yaml;

import java.io.Reader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * App stage 4, S4-01: the mailbox relay over HTTP on real PostgreSQL. Registration, login, mailboxes, quotas,
 * invites, turning off, the cleanup task, rate limits, the logging rule, and the agreement between the responses
 * and the OpenAPI contract ({@code docs/api/app-relay-api.yaml}).
 * <p>
 * Time is a {@link MutableClock} reset before every test. Calls come from a new client address each (the test
 * connects from loopback, so its {@code X-Forwarded-For} is believed, as behind the reverse proxy), unless a test
 * pins one. Small quotas and limits are configured so they can be reached.
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bot.mode=none", "off.live.enabled=false", "scheduler.enabled=false",
        "app-api.relay.cleanup.enabled=true",
        "app-api.relay.mailbox-max-messages=5", "app-api.relay.mailbox-max-size=600KB",
        "app-api.relay.page-max-size=300KB", "app-api.relay.max-request-size=1MB",
        "app-api.relay.rate-limit.public-per-minute=6", "app-api.relay.rate-limit.public-burst=10",
        "app-api.relay.rate-limit.device-per-minute=6", "app-api.relay.rate-limit.device-burst=40"})
@Import({TestTelegramConfig.class, RelayApiIT.Clocks.class})
class RelayApiIT {

    private static final String BASE = "/api/app/v1/relay";
    private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path OPENAPI = Path.of("..", "docs", "api", "app-relay-api.yaml");
    private static final AtomicInteger CLIENTS = new AtomicInteger();

    @TestConfiguration(proxyBeanMethods = false)
    static class Clocks {
        @Bean
        @Primary
        MutableClock relayTestClock() {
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
    @Autowired
    private RecurringTask<Void> relayCleanupTask;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    private final HttpClient httpClient = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    /** (method, path template) → statuses seen, checked against the contract after all tests. */
    private final Map<String, Set<Integer>> seen = Collections.synchronizedMap(new LinkedHashMap<>());
    /** When set, every call comes from this address; otherwise each from a new one. */
    private String pinnedClient;

    record Response(int status, String body, java.net.http.HttpHeaders headers) {
        JsonNode json() {
            try {
                return JSON.readTree(body);
            } catch (Exception e) {
                throw new AssertionError("not JSON: " + body, e);
            }
        }

        String error() {
            return json().get("error").asText();
        }
    }

    /** A registered, logged-in phone. */
    record Phone(TestDevice device, String token) {
        String id() {
            return device.id();
        }
    }

    @BeforeEach
    void resetClock() {
        clock.set(START);
        pinnedClient = null;
    }

    // ---- registration -------------------------------------------------------------------------------

    @Test
    void registrationIsIdempotentAndAnotherKeyIsAConflict() {
        TestDevice device = new TestDevice();

        Response created = register(device);
        assertThat(created.status()).isEqualTo(201);
        assertThat(fieldNames(created.json())).containsExactly("deviceId", "signKey", "boxKey");
        assertThat(created.json().get("deviceId").asText()).isEqualTo(device.id());
        assertThat(created.json().get("signKey").asText()).isEqualTo(device.signKeyB64());
        assertThat(created.json().get("boxKey").asText()).isEqualTo(device.boxKeyB64());
        assertThat(jdbc.queryForObject("SELECT last_seen_on FROM nutri_bot.relay_device WHERE device_id = ?",
                LocalDate.class, device.id())).isEqualTo(LocalDate.of(2026, 12, 16));

        assertThat(register(device).status()).isEqualTo(200);

        TestDevice squatter = new TestDevice(device.id());
        Response conflict = register(squatter);
        assertThat(conflict.status()).isEqualTo(409);
        assertThat(conflict.error()).isEqualTo("device_conflict");
        // the original keys stay
        assertThat(jdbc.queryForObject("SELECT sign_key FROM nutri_bot.relay_device WHERE device_id = ?",
                byte[].class, device.id())).isEqualTo(device.signKey());
    }

    @Test
    void registrationNeedsAValidSignatureAndWellFormedValues() {
        TestDevice device = new TestDevice();
        TestDevice other = new TestDevice();
        Map<String, Object> request = registerRequest(device);

        request.put("sig", other.registerSig());
        assertError(post("/devices", null, request), 401, "bad_signature");

        Map<String, Object> lowerCase = registerRequest(device);
        lowerCase.put("deviceId", device.id().toLowerCase());
        assertError(post("/devices", null, lowerCase), 400, "bad_request");

        Map<String, Object> padded = registerRequest(device);
        padded.put("signKey", device.signKeyB64() + "=");
        assertError(post("/devices", null, padded), 400, "bad_request");

        Map<String, Object> shortKey = registerRequest(device);
        shortKey.put("boxKey", RelayCrypto.b64(new byte[31]));
        assertError(post("/devices", null, shortKey), 400, "bad_request");

        assertError(post("/devices", null, "{\"deviceId\": nope"), 400, "bad_request");
        assertError(post("/devices", null, Map.of("deviceId", device.id())), 400, "bad_request");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.relay_device WHERE device_id = ?",
                Integer.class, device.id())).isZero();
    }

    // ---- login --------------------------------------------------------------------------------------

    @Test
    void loginWithAChallengeGivesAToken() throws Exception {
        TestDevice device = new TestDevice();
        assertThat(register(device).status()).isEqualTo(201);

        assertError(post("/auth/challenge", null, Map.of("deviceId", new TestDevice().id())), 404, "unknown_device");

        Response challenge = post("/auth/challenge", null, Map.of("deviceId", device.id()));
        assertThat(challenge.status()).isEqualTo(200);
        String nonce = challenge.json().get("nonce").asText();
        assertThat(nonce).matches("[A-Za-z0-9_-]{43}");
        assertThat(challenge.json().get("expiresAt").asLong()).isEqualTo(START.plus(Duration.ofMinutes(5)).toEpochMilli());

        Response token = post("/auth/token", null, tokenRequest(device, nonce));
        assertThat(token.status()).isEqualTo(200);
        String bearer = token.json().get("token").asText();
        assertThat(bearer).matches("[A-Za-z0-9_-]{43}");
        assertThat(token.json().get("expiresAt").asLong()).isEqualTo(START.plus(Duration.ofHours(1)).toEpochMilli());
        // only the hash is stored
        assertThat(jdbc.queryForObject("SELECT token_hash FROM nutri_bot.relay_token WHERE device_id = ?",
                byte[].class, device.id())).isEqualTo(RelayCrypto.sha256(RelayCrypto.fromB64(bearer)));

        assertThat(get("/devices/" + device.id(), bearer).status()).isEqualTo(200);
        // the challenge was used up
        assertError(post("/auth/token", null, tokenRequest(device, nonce)), 401, "bad_challenge");
    }

    @Test
    void aBadSignatureUsesTheChallengeUpAndForeignOrExpiredChallengesAreRefused() {
        TestDevice device = new TestDevice();
        TestDevice other = new TestDevice();
        register(device);
        register(other);

        String nonce = challenge(device);
        Map<String, Object> forged = tokenRequest(device, nonce);
        forged.put("sig", other.authSig(nonce, device.installation(), false));
        assertError(post("/auth/token", null, forged), 401, "bad_signature");
        assertError(post("/auth/token", null, tokenRequest(device, nonce)), 401, "bad_challenge");

        // another device's challenge
        String foreign = challenge(other);
        assertError(post("/auth/token", null, tokenRequest(device, foreign)), 401, "bad_challenge");
        // ... which is still the other device's
        assertThat(post("/auth/token", null, tokenRequest(other, foreign)).status()).isEqualTo(200);

        // an expired one
        String late = challenge(device);
        clock.set(START.plus(Duration.ofMinutes(5)));
        assertError(post("/auth/token", null, tokenRequest(device, late)), 401, "bad_challenge");

        // a nonce that was never issued
        assertError(post("/auth/token", null, tokenRequest(device, RelayCrypto.b64(new byte[32]))), 401, "bad_challenge");
    }

    @Test
    void theFirstInstallationIsActiveAndAnotherIsSupersededUntilItClaims() {
        TestDevice device = new TestDevice();
        register(device);
        String first = device.installation();
        String second = TestDevice.newInstallation();

        String firstToken = login(device);
        assertThat(activeInstallation(device)).isEqualTo(RelayCrypto.fromB64(first));
        // the same installation again: fine, and its earlier token stays valid
        String firstAgain = login(device);
        assertThat(get("/messages", firstToken).status()).isEqualTo(200);

        // the same identity on another installation (a restore on another phone)
        assertError(post("/auth/token", null, tokenRequest(device, challenge(device), second, false)), 409, "superseded");
        assertThat(get("/messages", firstToken).status()).isEqualTo(200);
        assertThat(activeInstallation(device)).isEqualTo(RelayCrypto.fromB64(first));

        // ... until it claims the device: the first installation's sessions end
        Response claimed = post("/auth/token", null, tokenRequest(device, challenge(device), second, true));
        assertThat(claimed.status()).isEqualTo(200);
        String secondToken = claimed.json().get("token").asText();
        assertThat(activeInstallation(device)).isEqualTo(RelayCrypto.fromB64(second));
        assertError(get("/messages", firstToken), 401, "unauthorized");
        assertError(get("/messages", firstAgain), 401, "unauthorized");
        assertThat(get("/messages", secondToken).status()).isEqualTo(200);
        assertError(post("/auth/token", null, tokenRequest(device, challenge(device), first, false)), 409, "superseded");
        // a claim from the active installation changes nothing
        Response again = post("/auth/token", null, tokenRequest(device, challenge(device), second, true));
        assertThat(again.status()).isEqualTo(200);
        assertThat(get("/messages", secondToken).status()).isEqualTo(200);

        // "Use it on this phone instead" on the first one
        assertThat(post("/auth/token", null, tokenRequest(device, challenge(device), first, true)).status()).isEqualTo(200);
        assertError(get("/messages", secondToken), 401, "unauthorized");
        assertThat(activeInstallation(device)).isEqualTo(RelayCrypto.fromB64(first));
    }

    @Test
    void theInstallationAndTheClaimAreSignedAndWellFormed() {
        TestDevice device = new TestDevice();
        register(device);
        login(device);
        String other = TestDevice.newInstallation();

        // a login signature turned into a claim
        String nonce = challenge(device);
        Map<String, Object> claim = tokenRequest(device, nonce, other, false);
        claim.put("claim", true);
        assertError(post("/auth/token", null, claim), 401, "bad_signature");
        // another installation id under the active one's signature
        String next = challenge(device);
        Map<String, Object> swapped = tokenRequest(device, next, device.installation(), false);
        swapped.put("installationId", other);
        assertError(post("/auth/token", null, swapped), 401, "bad_signature");
        assertThat(activeInstallation(device)).isEqualTo(RelayCrypto.fromB64(device.installation()));

        assertError(post("/auth/token", null, tokenRequest(device, challenge(device), RelayCrypto.b64(new byte[15]), false)),
                400, "bad_request");
        assertError(post("/auth/token", null, tokenRequest(device, challenge(device), device.installation() + "=", false)),
                400, "bad_request");
        Map<String, Object> claimWithoutInstallation = tokenRequestV1(device, challenge(device));
        claimWithoutInstallation.put("claim", true);
        assertError(post("/auth/token", null, claimWithoutInstallation), 400, "bad_request");
    }

    @Test
    void theFirstLoginFormatIsRefused() {
        TestDevice device = new TestDevice();
        register(device);

        // no installation id, signed "nt-relay-auth-v1": refused, on a new device and on an active one alike
        String nonce = challenge(device);
        assertError(post("/auth/token", null, tokenRequestV1(device, nonce)), 400, "bad_request");
        assertThat(activeInstallation(device)).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.relay_token WHERE device_id = ?",
                Integer.class, device.id())).isZero();

        login(device);
        assertError(post("/auth/token", null, tokenRequestV1(device, challenge(device))), 400, "bad_request");
        // a v1 signature under a v2 request does not pass either
        Map<String, Object> v1Signed = tokenRequest(device, challenge(device));
        v1Signed.put("sig", device.authSigV1(v1Signed.get("nonce").toString()));
        assertError(post("/auth/token", null, v1Signed), 401, "bad_signature");
    }

    @Test
    void aTokenExpiresAfterAnHourAndUnknownTokensAre401() {
        Phone phone = phone();
        assertThat(get("/messages", phone.token()).status()).isEqualTo(200);

        clock.set(START.plus(Duration.ofMinutes(59)));
        assertThat(get("/messages", phone.token()).status()).isEqualTo(200);

        clock.set(START.plus(Duration.ofMinutes(60)));
        Response expired = get("/messages", phone.token());
        assertError(expired, 401, "unauthorized");
        assertThat(expired.headers().firstValue("WWW-Authenticate")).contains("Bearer");

        assertError(get("/messages", null), 401, "unauthorized");
        assertError(get("/messages", RelayCrypto.b64(new byte[32])), 401, "unauthorized");
        assertError(get("/messages", "not a token"), 401, "unauthorized");
        // a new login works
        assertThat(get("/messages", login(phone.device())).status()).isEqualTo(200);
    }

    @Test
    void authenticatedCallsSetTheLastSeenDay() {
        Phone phone = phone();
        String lastSeen = "SELECT last_seen_on FROM nutri_bot.relay_device WHERE device_id = ?";
        assertThat(jdbc.queryForObject(lastSeen, LocalDate.class, phone.id())).isEqualTo(LocalDate.of(2026, 12, 16));

        clock.set(START.plus(Duration.ofMinutes(50))); // still the 16th, token still valid
        get("/messages", phone.token());
        assertThat(jdbc.queryForObject(lastSeen, LocalDate.class, phone.id())).isEqualTo(LocalDate.of(2026, 12, 16));

        clock.set(Instant.parse("2026-12-18T09:00:00Z"));
        get("/messages", login(phone.device()));
        assertThat(jdbc.queryForObject(lastSeen, LocalDate.class, phone.id())).isEqualTo(LocalDate.of(2026, 12, 18));
    }

    // ---- devices ------------------------------------------------------------------------------------

    @Test
    void publicKeysOfAnotherDevice() {
        Phone me = phone();
        Phone other = phone();

        Response device = get("/devices/" + other.id(), me.token());
        assertThat(device.status()).isEqualTo(200);
        assertThat(device.json().get("deviceId").asText()).isEqualTo(other.id());
        assertThat(device.json().get("signKey").asText()).isEqualTo(other.device().signKeyB64());
        assertThat(device.json().get("boxKey").asText()).isEqualTo(other.device().boxKeyB64());

        assertError(get("/devices/" + new TestDevice().id(), me.token()), 404, "unknown_device");
        assertError(get("/devices/not-an-id", me.token()), 404, "unknown_device");
        assertError(get("/devices/" + other.id(), null), 401, "unauthorized");
    }

    // ---- mailboxes ----------------------------------------------------------------------------------

    @Test
    void sendListAndAckWithPaging() {
        Phone alice = phone();
        Phone bob = phone();
        String nobody = new TestDevice().id();
        List<byte[]> bodies = List.of(RelayCrypto.randomBytes(1064), RelayCrypto.randomBytes(2088),
                RelayCrypto.randomBytes(1064));

        Response sent = post("/messages", alice.token(), Map.of("messages", List.of(
                message(bob.id(), bodies.get(0)), message(nobody, RelayCrypto.randomBytes(1064)),
                message(bob.id(), bodies.get(1)), message(bob.id(), bodies.get(2)))));

        assertThat(sent.status()).isEqualTo(200);
        JsonNode results = sent.json().get("results");
        assertThat(results).hasSize(4);
        assertThat(fieldNames(results.get(0))).containsExactly("to", "id");
        assertThat(results.get(0).get("to").asText()).isEqualTo(bob.id());
        assertThat(fieldNames(results.get(1))).containsExactly("to", "error");
        assertThat(results.get(1).get("to").asText()).isEqualTo(nobody);
        assertThat(results.get(1).get("error").asText()).isEqualTo("unknown_recipient");
        long first = results.get(0).get("id").asLong();
        assertThat(results.get(2).get("id").asLong()).isGreaterThan(first);
        assertThat(results.get(3).get("id").asLong()).isGreaterThan(results.get(2).get("id").asLong());

        // page 1 of 2
        clock.set(START.plus(Duration.ofMinutes(1)));
        JsonNode page = get("/messages?limit=2", bob.token()).json();
        assertThat(fieldNames(page)).containsExactly("messages", "more");
        assertThat(page.get("more").asBoolean()).isTrue();
        assertThat(page.get("messages")).hasSize(2);
        JsonNode message = page.get("messages").get(0);
        assertThat(fieldNames(message)).containsExactly("id", "from", "body", "receivedAt");
        assertThat(message.get("id").asLong()).isEqualTo(first);
        assertThat(message.get("from").asText()).isEqualTo(alice.id());
        assertThat(RelayCrypto.fromB64(message.get("body").asText())).isEqualTo(bodies.get(0));
        assertThat(message.get("receivedAt").asLong()).isEqualTo(START.toEpochMilli());
        assertThat(RelayCrypto.fromB64(page.get("messages").get(1).get("body").asText())).isEqualTo(bodies.get(1));

        // page 2
        long last = page.get("messages").get(1).get("id").asLong();
        JsonNode rest = get("/messages?after=" + last + "&limit=2", bob.token()).json();
        assertThat(rest.get("more").asBoolean()).isFalse();
        assertThat(rest.get("messages")).hasSize(1);
        assertThat(RelayCrypto.fromB64(rest.get("messages").get(0).get("body").asText())).isEqualTo(bodies.get(2));
        // the default page has them all; reading deleted nothing
        assertThat(get("/messages", bob.token()).json().get("messages")).hasSize(3);
        // alice's own mailbox is empty
        assertThat(get("/messages", alice.token()).json().get("messages")).isEmpty();

        // only the owner can ack
        Response foreign = post("/messages/ack", alice.token(), Map.of("ids", List.of(first, last)));
        assertThat(foreign.json().get("deleted").asInt()).isZero();
        Response acked = post("/messages/ack", bob.token(), Map.of("ids", List.of(first, last, 999_999_999L)));
        assertThat(acked.status()).isEqualTo(200);
        assertThat(fieldNames(acked.json())).containsExactly("deleted");
        assertThat(acked.json().get("deleted").asInt()).isEqualTo(2);
        assertThat(get("/messages", bob.token()).json().get("messages")).hasSize(1);
        assertThat(post("/messages/ack", bob.token(), Map.of("ids", List.of())).json().get("deleted").asInt()).isZero();

        assertError(get("/messages?limit=0", bob.token()), 400, "bad_request");
        assertError(get("/messages?limit=101", bob.token()), 400, "bad_request");
        assertError(get("/messages?after=-1", bob.token()), 400, "bad_request");
        assertError(get("/messages?limit=many", bob.token()), 400, "bad_request");
        assertThat(get("/messages?limit=100", bob.token()).status()).isEqualTo(200);
        List<Long> tooMany = new ArrayList<>();
        for (long i = 0; i < 501; i++) {
            tooMany.add(i);
        }
        assertError(post("/messages/ack", bob.token(), Map.of("ids", tooMany)), 400, "bad_request");
        assertError(post("/messages/ack", bob.token(), "{\"ids\": [\"x\"]}"), 400, "bad_request");
    }

    @Test
    void quotaAndSizeAreCheckedPerMessage() {
        Phone sender = phone();
        Phone small = phone();
        Phone full = phone();
        Phone big = phone();

        // count: 5 messages per mailbox in this test configuration
        List<Map<String, Object>> six = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            six.add(message(small.id(), RelayCrypto.randomBytes(1064)));
        }
        JsonNode counted = post("/messages", sender.token(), Map.of("messages", six)).json().get("results");
        for (int i = 0; i < 5; i++) {
            assertThat(counted.get(i).has("id")).as("message " + i).isTrue();
        }
        assertThat(counted.get(5).get("error").asText()).isEqualTo("mailbox_full");

        // bytes: 600 KiB per mailbox here; three of 200 KiB fill it exactly
        JsonNode sized = post("/messages", sender.token(), Map.of("messages", List.of(
                message(full.id(), RelayCrypto.randomBytes(204_800)), message(full.id(), RelayCrypto.randomBytes(204_800)),
                message(full.id(), RelayCrypto.randomBytes(204_800)), message(full.id(), RelayCrypto.randomBytes(1064)),
                message(small.id(), RelayCrypto.randomBytes(1064))))).json().get("results");
        assertThat(sized.get(2).has("id")).isTrue();
        assertThat(sized.get(3).get("error").asText()).isEqualTo("mailbox_full");
        assertThat(sized.get(4).get("error").asText()).isEqualTo("mailbox_full"); // still full by count
        // acking makes room again
        List<Long> ids = new ArrayList<>();
        get("/messages", small.token()).json().get("messages").forEach(m -> ids.add(m.get("id").asLong()));
        post("/messages/ack", small.token(), Map.of("ids", ids.subList(0, 1)));
        JsonNode again = post("/messages", sender.token(), Map.of("messages",
                List.of(message(small.id(), RelayCrypto.randomBytes(1064))))).json().get("results");
        assertThat(again.get(0).has("id")).isTrue();

        // size: 262 144 bytes decoded is the largest message
        JsonNode limits = post("/messages", sender.token(), Map.of("messages", List.of(
                message(big.id(), RelayCrypto.randomBytes(RelayService.MAX_MESSAGE_BYTES)),
                message(big.id(), RelayCrypto.randomBytes(RelayService.MAX_MESSAGE_BYTES + 1))))).json().get("results");
        assertThat(limits.get(0).has("id")).isTrue();
        assertThat(fieldNames(limits.get(1))).containsExactly("to", "error");
        assertThat(limits.get(1).get("error").asText()).isEqualTo("too_large");

        // a page ends after 300 KiB of ciphertext here (at least one message)
        post("/messages", sender.token(), Map.of("messages", List.of(message(big.id(), RelayCrypto.randomBytes(102_400)))));
        JsonNode page = get("/messages", big.token()).json();
        assertThat(page.get("messages")).hasSize(1);
        assertThat(page.get("more").asBoolean()).isTrue();
        long after = page.get("messages").get(0).get("id").asLong();
        JsonNode next = get("/messages?after=" + after, big.token()).json();
        assertThat(next.get("messages")).hasSize(1);
        assertThat(next.get("more").asBoolean()).isFalse();
    }

    @Test
    void malformedSendsAreRefusedWholeAndBigRequestsBeforeTheyAreRead() throws Exception {
        Phone sender = phone();
        Phone receiver = phone();

        List<Map<String, Object>> fiftyOne = new ArrayList<>();
        for (int i = 0; i < 51; i++) {
            fiftyOne.add(message(receiver.id(), new byte[]{1}));
        }
        assertError(post("/messages", sender.token(), Map.of("messages", fiftyOne)), 400, "bad_request");
        assertError(post("/messages", sender.token(), Map.of("messages", List.of())), 400, "bad_request");
        assertError(post("/messages", sender.token(), Map.of("messages", List.of(
                message(receiver.id(), new byte[]{1}), Map.of("to", receiver.id(), "body", "AAE=")))), 400, "bad_request");
        assertError(post("/messages", sender.token(), Map.of("messages", List.of(
                message(receiver.id(), new byte[]{1}), Map.of("to", "nobody", "body", "AAE")))), 400, "bad_request");
        assertError(post("/messages", sender.token(), Map.of("messages", List.of(Map.of("to", receiver.id(), "body", "")))),
                400, "bad_request");
        assertThat(get("/messages", receiver.token()).json().get("messages")).isEmpty();

        // 1 MiB request limit in this test configuration: refused before the body is read
        String huge = JSON.writeValueAsString(Map.of("messages", List.of(message(receiver.id(), new byte[800_000]))));
        assertThat(huge.length()).isGreaterThan(1_048_576);
        assertError(post("/messages", sender.token(), huge), 413, "request_too_large");

        // a body without Content-Length cannot be measured first
        HttpRequest chunked = request("/messages", sender.token())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.fromPublisher(HttpRequest.BodyPublishers.ofString(
                        JSON.writeValueAsString(Map.of("messages", List.of(message(receiver.id(), new byte[]{1})))))))
                .build();
        assertError(send(chunked, "POST", "/messages"), 411, "length_required");
        assertThat(get("/messages", receiver.token()).json().get("messages")).isEmpty();
    }

    // ---- invites ------------------------------------------------------------------------------------

    @Test
    void anInviteIsReadUsedOnceAndThenGone() {
        Phone coach = phone();
        Phone student = phone();
        String inviteId = inviteId();
        byte[] payload = RelayCrypto.randomBytes(300);

        Response created = post("/invites", coach.token(), Map.of("inviteId", inviteId, "payload", RelayCrypto.b64(payload)));
        assertThat(created.status()).isEqualTo(201);
        assertThat(fieldNames(created.json())).containsExactly("expiresAt");
        long expiresAt = START.plus(Duration.ofDays(7)).toEpochMilli();
        assertThat(created.json().get("expiresAt").asLong()).isEqualTo(expiresAt);
        assertError(post("/invites", student.token(), Map.of("inviteId", inviteId, "payload", "AAE")), 409, "invite_exists");

        // reading needs no token
        Response read = get("/invites/" + inviteId, null);
        assertThat(read.status()).isEqualTo(200);
        assertThat(fieldNames(read.json())).containsExactly("payload", "expiresAt");
        assertThat(RelayCrypto.fromB64(read.json().get("payload").asText())).isEqualTo(payload);
        assertThat(read.json().get("expiresAt").asLong()).isEqualTo(expiresAt);

        // only the coach who made it can cancel it
        assertError(delete("/invites/" + inviteId, student.token()), 404, "unknown_invite");
        assertThat(get("/invites/" + inviteId, null).status()).isEqualTo(200);

        Response used = post("/invites/" + inviteId + "/use", student.token(), null);
        assertThat(used.status()).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT payload IS NULL AND used_at IS NOT NULL FROM nutri_bot.relay_invite"
                + " WHERE invite_id = ?", Boolean.class, inviteId)).isTrue();
        assertError(post("/invites/" + inviteId + "/use", student.token(), null), 410, "invite_gone");
        assertError(get("/invites/" + inviteId, null), 410, "invite_gone");

        assertError(get("/invites/" + inviteId(), null), 404, "unknown_invite");
        assertError(get("/invites/short", null), 404, "unknown_invite");
        assertError(post("/invites/" + inviteId() + "/use", student.token(), null), 404, "unknown_invite");
        assertError(post("/invites/" + inviteId + "/use", null, null), 401, "unauthorized");
    }

    @Test
    void aCancelledInviteIsUnknownAndAnExpiredOneGone() {
        Phone coach = phone();
        Phone student = phone();

        String cancelled = createInvite(coach);
        assertThat(delete("/invites/" + cancelled, coach.token()).status()).isEqualTo(204);
        assertError(get("/invites/" + cancelled, null), 404, "unknown_invite");
        assertError(post("/invites/" + cancelled + "/use", student.token(), null), 404, "unknown_invite");
        assertError(delete("/invites/" + cancelled, coach.token()), 404, "unknown_invite");

        String expiring = createInvite(coach);
        clock.set(START.plus(Duration.ofDays(7)).minusSeconds(1));
        assertThat(get("/invites/" + expiring, null).status()).isEqualTo(200);
        clock.set(START.plus(Duration.ofDays(7)));
        assertError(get("/invites/" + expiring, null), 410, "invite_gone");
        assertError(post("/invites/" + expiring + "/use", login(student.device()), null), 410, "invite_gone");

        // the cleanup deletes it, from then on it is unknown
        runCleanup();
        assertError(get("/invites/" + expiring, null), 404, "unknown_invite");
    }

    @Test
    void invitePayloadAndIdAreChecked() {
        Phone coach = phone();
        assertError(post("/invites", coach.token(), Map.of("inviteId", inviteId(),
                "payload", RelayCrypto.b64(new byte[RelayService.MAX_INVITE_PAYLOAD_BYTES + 1]))), 400, "too_large");
        assertThat(post("/invites", coach.token(), Map.of("inviteId", inviteId(),
                "payload", RelayCrypto.b64(new byte[RelayService.MAX_INVITE_PAYLOAD_BYTES]))).status()).isEqualTo(201);
        assertError(post("/invites", coach.token(), Map.of("inviteId", "too-short", "payload", "AAE")), 400, "bad_request");
        assertError(post("/invites", coach.token(), Map.of("inviteId", inviteId(), "payload", "")), 400, "bad_request");
        assertError(post("/invites", null, Map.of("inviteId", inviteId(), "payload", "AAE")), 401, "unauthorized");
    }

    // ---- turning off --------------------------------------------------------------------------------

    @Test
    void turningOffDeletesTheMailboxTokensChallengesAndInvites() {
        Phone alice = phone();
        Phone bob = phone();
        post("/messages", alice.token(), Map.of("messages", List.of(message(bob.id(), new byte[]{1}),
                message(bob.id(), new byte[]{2}))));
        post("/messages", bob.token(), Map.of("messages", List.of(message(alice.id(), new byte[]{3}))));
        String invite = createInvite(bob);
        challenge(bob.device()); // left open

        assertThat(delete("/devices/me", bob.token()).status()).isEqualTo(204);

        for (String table : List.of("relay_device", "relay_token", "relay_challenge", "relay_invite")) {
            String column = table.equals("relay_invite") ? "coach_device_id" : "device_id";
            assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot." + table + " WHERE " + column + " = ?",
                    Integer.class, bob.id())).as(table).isZero();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.relay_message WHERE recipient = ?",
                Integer.class, bob.id())).isZero();
        assertError(get("/messages", bob.token()), 401, "unauthorized");
        assertError(get("/invites/" + invite, null), 404, "unknown_invite");
        assertError(get("/devices/" + bob.id(), alice.token()), 404, "unknown_device");
        // what bob sent is still delivered
        JsonNode inbox = get("/messages", alice.token()).json().get("messages");
        assertThat(inbox).hasSize(1);
        assertThat(inbox.get(0).get("from").asText()).isEqualTo(bob.id());
        assertThat(post("/messages", alice.token(), Map.of("messages", List.of(message(bob.id(), new byte[]{4}))))
                .json().get("results").get(0).get("error").asText()).isEqualTo("unknown_recipient");

        // the same id can come back (e.g. restored from the phrase)
        assertThat(register(bob.device()).status()).isEqualTo(201);
        String token = login(bob.device());
        assertThat(get("/messages", token).json().get("messages")).isEmpty();
        // the relay-wide count followed the cascade
        assertUsageMatchesTheMailboxes();
    }

    // ---- retention ----------------------------------------------------------------------------------

    @Test
    void theCleanupTaskDeletesOldMessagesAndExpiredInvitesTokensAndChallenges() {
        assertThat(relayCleanupTask.getName()).isEqualTo(RelayCleanupJob.TASK_NAME);
        Phone alice = phone();
        Phone bob = phone();
        long old = sendOne(alice.token(), bob.id());
        String expiredInvite = createInvite(alice);
        String usedInvite = createInvite(alice);
        post("/invites/" + usedInvite + "/use", bob.token(), null);
        challenge(alice.device());

        clock.set(START.plus(Duration.ofDays(29)));
        String aliceLater = login(alice.device());
        long recent = sendOne(aliceLater, bob.id());
        String openInvite = createInvite(alice, aliceLater);

        clock.set(START.plus(Duration.ofDays(30)));
        String challengeNow = challenge(alice.device());
        runCleanup();

        assertThat(messageIds(bob.id())).containsExactly(old, recent); // exactly 30 days: kept

        clock.set(START.plus(Duration.ofDays(30)).plusSeconds(1));
        runCleanup();

        assertThat(messageIds(bob.id())).containsExactly(recent);
        // the unused and the used invite expired on day 7; the one from day 29 is still open
        assertThat(inviteIds(alice.id())).containsExactly(openInvite).doesNotContain(expiredInvite, usedInvite);
        // tokens: the first day's and alice's from day 29 (valid 1 hour) are all expired and gone
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.relay_token WHERE device_id IN (?, ?)",
                Integer.class, alice.id(), bob.id())).isZero();
        // challenges: the one of the first day is gone, today's is still valid and usable
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.relay_challenge WHERE device_id = ?",
                Integer.class, alice.id())).isEqualTo(1);
        assertThat(post("/auth/token", null, tokenRequest(alice.device(), challengeNow)).status()).isEqualTo(200);
        // the devices themselves stay (seen within 180 days)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.relay_device WHERE device_id IN (?, ?)",
                Integer.class, alice.id(), bob.id())).isEqualTo(2);
        assertUsageMatchesTheMailboxes();
    }

    @Test
    void theCleanupTaskDeletesDevicesUnseenFor180DaysAndDevicesThatNeverLoggedInAfter7Days() {
        Phone active = phone();
        Phone idle = phone();
        TestDevice neverLoggedIn = new TestDevice();
        register(neverLoggedIn);
        sendOne(active.token(), idle.id());
        sendOne(idle.token(), active.id());
        createInvite(idle);
        long usageBefore = totalUsage();

        // day 7 exactly: the unused device is still there
        clock.set(START.plus(Duration.ofDays(7)));
        runCleanup();
        assertThat(deviceExists(neverLoggedIn.id())).isTrue();
        clock.set(START.plus(Duration.ofDays(7)).plusSeconds(1));
        runCleanup();
        assertThat(deviceExists(neverLoggedIn.id())).isFalse();
        assertThat(deviceExists(idle.id())).isTrue();

        // the active phone keeps coming back; the idle one was last seen on day 0
        clock.set(START.plus(Duration.ofDays(150)));
        login(active.device());
        clock.set(START.plus(Duration.ofDays(180)));
        runCleanup();
        assertThat(deviceExists(idle.id())).as("seen 180 days ago: kept").isTrue();
        clock.set(START.plus(Duration.ofDays(181)));
        runCleanup();
        assertThat(deviceExists(idle.id())).isFalse();
        assertThat(deviceExists(active.id())).isTrue();
        // everything of it went: its invites and the counts; what it sent stays deliverable (but is 30 days old here)
        assertThat(inviteIds(idle.id())).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.relay_sender_day WHERE device_id = ?",
                Integer.class, idle.id())).isZero();
        assertThat(totalUsage()).isLessThan(usageBefore);
        assertUsageMatchesTheMailboxes();
        // a phone that comes back after that registers again
        assertThat(register(idle.device()).status()).isEqualTo(201);
        assertThat(get("/messages", login(active.device())).status()).isEqualTo(200);
    }

    @Test
    void sendsAreCountedPerSenderAndDayAndOldDaysAreForgotten() {
        Phone sender = phone();
        Phone recipient = phone();
        sendOne(sender.token(), recipient.id());
        sendOne(sender.token(), recipient.id());
        assertThat(jdbc.queryForObject("SELECT bytes FROM nutri_bot.relay_sender_day WHERE device_id = ? AND day = ?",
                Long.class, sender.id(), LocalDate.of(2026, 12, 16))).isEqualTo(2 * 1064L);
        // refused messages cost nothing
        post("/messages", sender.token(), Map.of("messages",
                List.of(message(recipient.id(), RelayCrypto.randomBytes(RelayService.MAX_MESSAGE_BYTES + 1)))));
        assertThat(jdbc.queryForObject("SELECT bytes FROM nutri_bot.relay_sender_day WHERE device_id = ?",
                Long.class, sender.id())).isEqualTo(2 * 1064L);

        clock.set(START.plus(Duration.ofDays(1)));
        runCleanup();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.relay_sender_day WHERE device_id = ?",
                Integer.class, sender.id())).isZero();
    }

    // ---- rate limits --------------------------------------------------------------------------------

    @Test
    void callsWithoutATokenAreLimitedPerAddress() {
        TestDevice device = new TestDevice();
        register(device);
        pinnedClient = "203.0.113.77";

        for (int i = 0; i < 10; i++) {
            assertThat(post("/auth/challenge", null, Map.of("deviceId", device.id())).status()).as("call " + i).isEqualTo(200);
        }
        Response limited = post("/auth/challenge", null, Map.of("deviceId", device.id()));
        assertError(limited, 429, "rate_limited");
        assertThat(Integer.parseInt(limited.headers().firstValue("Retry-After").orElseThrow())).isBetween(1, 10);
        assertError(get("/invites/" + inviteId(), null), 429, "rate_limited");

        pinnedClient = "203.0.113.78";
        assertThat(post("/auth/challenge", null, Map.of("deviceId", device.id())).status()).isEqualTo(200);
    }

    @Test
    void callsWithATokenAreLimitedPerDevice() {
        Phone phone = phone();
        Phone other = phone();
        int allowed = 0;
        Response response;
        while ((response = get("/messages", phone.token())).status() == 200 && allowed < 100) {
            allowed++;
        }
        assertThat(allowed).isBetween(40, 45); // burst 40, refilled at 6 per minute
        assertError(response, 429, "rate_limited");
        assertThat(response.headers().firstValue("Retry-After")).isPresent();
        assertThat(get("/messages", other.token()).status()).isEqualTo(200);
    }

    @Test
    void anUnknownRelayPathIsAJson404AndTheFoodApiStillRefusesBodies() throws Exception {
        assertError(get("/nothing/here", null), 404, "not_found");

        HttpRequest withBody = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/app/v1/foods/search?q=rice"))
                .header("X-Forwarded-For", nextClient())
                .method("GET", HttpRequest.BodyPublishers.ofString("{\"user\":1}"))
                .build();
        HttpResponse<String> refused = httpClient.send(withBody, HttpResponse.BodyHandlers.ofString());
        assertThat(refused.statusCode()).isEqualTo(413);
        assertThat(refused.body()).isEqualTo("{\"error\":\"body_not_allowed\"}");
    }

    // ---- privacy ------------------------------------------------------------------------------------

    /**
     * The logging rule: during a whole flow (with errors) nothing a client sent or received appears in any log
     * event: no device id, token, nonce, signature, key, invite id, ciphertext or client address.
     */
    @Test
    void noRelayEndpointLogsABodyOrAnIdentifier() throws Exception {
        List<ILoggingEvent> events = new CopyOnWriteArrayList<>();
        AppenderBase<ILoggingEvent> appender = new AppenderBase<>() {
            @Override
            protected void append(ILoggingEvent event) {
                events.add(event);
            }
        };
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        appender.start();
        root.addAppender(appender);
        List<String> secrets = new ArrayList<>();
        int before = CLIENTS.get();
        try {
            TestDevice coachDevice = new TestDevice();
            TestDevice studentDevice = new TestDevice();
            register(coachDevice);
            register(studentDevice);
            String nonce = challenge(coachDevice);
            secrets.add(nonce);
            Map<String, Object> tokenRequest = tokenRequest(coachDevice, nonce);
            secrets.add((String) tokenRequest.get("sig"));
            String coachToken = post("/auth/token", null, tokenRequest).json().get("token").asText();
            String studentToken = login(studentDevice);
            Phone coach = new Phone(coachDevice, coachToken);
            Phone student = new Phone(studentDevice, studentToken);
            secrets.addAll(List.of(coach.id(), student.id(), coachToken, studentToken,
                    coachDevice.signKeyB64(), coachDevice.boxKeyB64(), studentDevice.signKeyB64(),
                    coachDevice.registerSig()));

            get("/devices/" + student.id(), coach.token());
            get("/devices/" + new TestDevice().id(), coach.token());
            String invite = createInvite(coach);
            secrets.add(invite);
            get("/invites/" + invite, null);
            post("/invites", coach.token(), Map.of("inviteId", invite, "payload", "AAE")); // 409
            post("/invites/" + invite + "/use", student.token(), null);
            post("/invites/" + invite + "/use", student.token(), null); // 410
            String cancelled = createInvite(coach);
            secrets.add(cancelled);
            delete("/invites/" + cancelled, student.token()); // 404
            delete("/invites/" + cancelled, coach.token());

            byte[] ciphertext = RelayCrypto.randomBytes(2088);
            String body = RelayCrypto.b64(ciphertext);
            secrets.add(body.substring(0, 40));
            String unknown = new TestDevice().id();
            secrets.add(unknown);
            post("/messages", student.token(), Map.of("messages", List.of(message(coach.id(), ciphertext),
                    message(unknown, ciphertext))));
            JsonNode inbox = get("/messages", coach.token()).json().get("messages");
            post("/messages/ack", coach.token(), Map.of("ids", List.of(inbox.get(0).get("id").asLong())));
            post("/messages", student.token(), "{\"messages\": [{\"to\": \"" + coach.id() + "\", \"body\": \"secret-ciphertext-text"); // broken JSON
            secrets.add("secret-ciphertext-text");
            post("/messages", student.token(), Map.of("messages", List.of(Map.of("to", coach.id(), "body", "!!bad-body!!"))));
            secrets.add("!!bad-body!!");
            get("/messages", "wrong-token-" + coachToken.substring(0, 10));
            post("/auth/token", null, tokenRequest(coachDevice, nonce)); // reused challenge
            register(new TestDevice(student.id())); // 409
            delete("/devices/me", student.token());
            get("/messages", student.token()); // 401 after turning off
        } finally {
            root.detachAppender(appender);
            appender.stop();
        }
        for (int i = before + 1; i <= CLIENTS.get(); i++) {
            secrets.add(clientAddress(i));
        }
        secrets.add("127.0.0.1");
        secrets.add("0:0:0:0:0:0:0:1");

        List<String> lines = events.stream().map(RelayApiIT::render).toList();
        assertThat(lines).anyMatch(line -> line.matches(".*relay\\.access.* POST /api/app/v1/relay/messages 200 \\d+ ms.*"));
        assertThat(lines).anyMatch(line -> line.contains("POST /api/app/v1/relay/invites/{inviteId}/use 410"));
        assertThat(lines).anyMatch(line -> line.contains("DELETE /api/app/v1/relay/devices/me 204"));
        for (String secret : secrets) {
            assertThat(lines).as("log lines containing " + secret).noneMatch(line -> line.contains(secret));
        }
    }

    // ---- contract -----------------------------------------------------------------------------------

    /**
     * The OpenAPI file is the contract the app is written against: its paths and methods must be exactly the
     * relay's endpoints, and its response schemas must list exactly the fields the server sends.
     */
    @Test
    @SuppressWarnings("unchecked")
    void openApiContractAgreesWithTheEndpointsAndResponses() throws Exception {
        Map<String, Object> openApi = openApi();
        Map<String, Object> schemas = (Map<String, Object>) ((Map<String, Object>) openApi.get("components")).get("schemas");
        Map<String, Object> paths = (Map<String, Object>) openApi.get("paths");

        Set<String> documented = new TreeSet<>();
        paths.forEach((path, operations) -> ((Map<String, Object>) operations).keySet()
                .forEach(method -> documented.add(method.toUpperCase() + " " + path)));
        Set<String> served = new TreeSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : mappings.getHandlerMethods().entrySet()) {
            if (entry.getValue().getBeanType() == RelayController.class) {
                for (String pattern : entry.getKey().getPatternValues()) {
                    entry.getKey().getMethodsCondition().getMethods().forEach(method -> served.add(method.name() + " " + pattern));
                }
            }
        }
        assertThat(documented).isEqualTo(served);

        Phone alice = phone();
        Phone bob = phone();
        TestDevice fresh = new TestDevice();
        assertThat(properties(schemas, "Device")).containsExactlyElementsOf(fieldNames(register(fresh).json()));
        assertThat(properties(schemas, "Device")).containsExactlyElementsOf(fieldNames(get("/devices/" + bob.id(), alice.token()).json()));
        assertThat(properties(schemas, "Challenge")).containsExactlyElementsOf(
                fieldNames(post("/auth/challenge", null, Map.of("deviceId", fresh.id())).json()));
        String nonce = challenge(fresh);
        assertThat(properties(schemas, "Token")).containsExactlyElementsOf(
                fieldNames(post("/auth/token", null, tokenRequest(fresh, nonce)).json()));
        JsonNode sent = post("/messages", alice.token(), Map.of("messages", List.of(message(bob.id(), new byte[]{1}),
                message(new TestDevice().id(), new byte[]{1})))).json();
        assertThat(properties(schemas, "SendResponse")).containsExactlyElementsOf(fieldNames(sent));
        assertThat(properties(schemas, "SendResult")).containsAll(fieldNames(sent.get("results").get(0)))
                .containsAll(fieldNames(sent.get("results").get(1)));
        JsonNode page = get("/messages", bob.token()).json();
        assertThat(properties(schemas, "MessagePage")).containsExactlyElementsOf(fieldNames(page));
        assertThat(properties(schemas, "Message")).containsExactlyElementsOf(fieldNames(page.get("messages").get(0)));
        assertThat(properties(schemas, "AckResponse")).containsExactlyElementsOf(
                fieldNames(post("/messages/ack", bob.token(), Map.of("ids", List.of(1L))).json()));
        String invite = inviteId();
        assertThat(properties(schemas, "InviteCreated")).containsExactlyElementsOf(
                fieldNames(post("/invites", alice.token(), Map.of("inviteId", invite, "payload", "AAE")).json()));
        assertThat(properties(schemas, "Invite")).containsExactlyElementsOf(fieldNames(get("/invites/" + invite, null).json()));
        assertThat(properties(schemas, "Error")).containsExactlyElementsOf(fieldNames(get("/invites/" + inviteId(), null).json()));

        // the request schemas name the fields the tests (as a client) send
        assertThat(properties(schemas, "RegisterRequest")).containsExactlyElementsOf(registerRequest(fresh).keySet());
        assertThat(properties(schemas, "TokenRequest")).containsExactlyElementsOf(
                tokenRequest(fresh, nonce, fresh.installation(), true).keySet());
        assertThat(properties(schemas, "OutgoingMessage")).containsExactlyElementsOf(message(bob.id(), new byte[1]).keySet());
    }

    /** Every status a test saw is documented for its operation. */
    @AfterAll
    @SuppressWarnings("unchecked")
    void everyStatusSeenIsDocumented() throws Exception {
        Map<String, Object> paths = (Map<String, Object>) openApi().get("paths");
        for (Map.Entry<String, Set<Integer>> entry : seen.entrySet()) {
            String method = entry.getKey().substring(0, entry.getKey().indexOf(' ')).toLowerCase();
            String path = entry.getKey().substring(entry.getKey().indexOf(' ') + 1);
            Map<String, Object> operation = null;
            for (Map.Entry<String, Object> documented : paths.entrySet()) {
                Map<String, Object> operations = (Map<String, Object>) documented.getValue();
                String regex = documented.getKey().replaceAll("\\{[^}]+}", "[^/]+");
                if (path.matches(regex) && operations.containsKey(method)) {
                    operation = (Map<String, Object>) operations.get(method);
                    break;
                }
            }
            if (operation == null) {
                assertThat(entry.getValue()).as(entry.getKey() + " is not a relay endpoint").containsOnly(404);
                continue;
            }
            Set<String> statuses = ((Map<String, Object>) operation.get("responses")).keySet().stream()
                    .map(String::valueOf).collect(Collectors.toSet());
            for (Integer status : entry.getValue()) {
                assertThat(statuses).as(entry.getKey() + " answered " + status).contains(String.valueOf(status));
            }
        }
        assertThat(seen).isNotEmpty();
    }

    // ---- helpers ------------------------------------------------------------------------------------

    private Phone phone() {
        TestDevice device = new TestDevice();
        assertThat(register(device).status()).isEqualTo(201);
        return new Phone(device, login(device));
    }

    private Response register(TestDevice device) {
        return post("/devices", null, registerRequest(device));
    }

    private static Map<String, Object> registerRequest(TestDevice device) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("deviceId", device.id());
        request.put("signKey", device.signKeyB64());
        request.put("boxKey", device.boxKeyB64());
        request.put("sig", device.registerSig());
        return request;
    }

    private String challenge(TestDevice device) {
        Response response = post("/auth/challenge", null, Map.of("deviceId", device.id()));
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return response.json().get("nonce").asText();
    }

    private static Map<String, Object> tokenRequest(TestDevice device, String nonce) {
        return tokenRequest(device, nonce, device.installation(), false);
    }

    private static Map<String, Object> tokenRequest(TestDevice device, String nonce, String installation, boolean claim) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("deviceId", device.id());
        request.put("nonce", nonce);
        request.put("installationId", installation);
        if (claim) {
            request.put("claim", true);
        }
        request.put("sig", device.authSig(nonce, installation, claim));
        return request;
    }

    /** The first login format: no installation id. */
    private static Map<String, Object> tokenRequestV1(TestDevice device, String nonce) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("deviceId", device.id());
        request.put("nonce", nonce);
        request.put("sig", device.authSigV1(nonce));
        return request;
    }

    private byte[] activeInstallation(TestDevice device) {
        return jdbc.queryForObject("SELECT installation_id FROM nutri_bot.relay_device WHERE device_id = ?",
                byte[].class, device.id());
    }

    private String login(TestDevice device) {
        Response response = post("/auth/token", null, tokenRequest(device, challenge(device)));
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return response.json().get("token").asText();
    }

    private static Map<String, Object> message(String to, byte[] body) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("to", to);
        message.put("body", RelayCrypto.b64(body));
        return message;
    }

    private long sendOne(String token, String to) {
        Response response = post("/messages", token, Map.of("messages", List.of(message(to, RelayCrypto.randomBytes(1064)))));
        return response.json().get("results").get(0).get("id").asLong();
    }

    private static String inviteId() {
        return RelayCrypto.b64(RelayCrypto.sha256(RelayCrypto.randomBytes(16)));
    }

    private String createInvite(Phone coach) {
        return createInvite(coach, coach.token());
    }

    private String createInvite(Phone coach, String token) {
        String id = inviteId();
        Response response = post("/invites", token, Map.of("inviteId", id, "payload", RelayCrypto.b64(RelayCrypto.randomBytes(200))));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return id;
    }

    private void runCleanup() {
        relayCleanupTask.execute(relayCleanupTask.instance(RecurringTask.INSTANCE), null);
    }

    private long totalUsage() {
        return jdbc.queryForObject("SELECT total_bytes FROM nutri_bot.relay_usage WHERE id = 1", Long.class);
    }

    /** The triggers keep {@code relay_usage} equal to the sum of the mailboxes (inserts, acks, cascades, cleanup). */
    private void assertUsageMatchesTheMailboxes() {
        assertThat(totalUsage()).isEqualTo(jdbc.queryForObject(
                "SELECT coalesce(sum(size), 0) FROM nutri_bot.relay_message", Long.class));
    }

    private boolean deviceExists(String deviceId) {
        return jdbc.queryForObject("SELECT count(*) FROM nutri_bot.relay_device WHERE device_id = ?",
                Integer.class, deviceId) == 1;
    }

    private List<Long> messageIds(String recipient) {
        return jdbc.queryForList("SELECT id FROM nutri_bot.relay_message WHERE recipient = ? ORDER BY id", Long.class, recipient);
    }

    private List<String> inviteIds(String coach) {
        return jdbc.queryForList("SELECT invite_id FROM nutri_bot.relay_invite WHERE coach_device_id = ?", String.class, coach);
    }

    private Response get(String path, String token) {
        return send(request(path, token).GET().build(), "GET", path);
    }

    private Response delete(String path, String token) {
        return send(request(path, token).DELETE().build(), "DELETE", path);
    }

    /** {@code body}: a String is sent as it is, anything else as JSON, null as no body. */
    private Response post(String path, String token, Object body) {
        HttpRequest.BodyPublisher publisher;
        try {
            publisher = body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body instanceof String text ? text : JSON.writeValueAsString(body));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return send(request(path, token).header("Content-Type", "application/json").POST(publisher).build(), "POST", path);
    }

    private HttpRequest.Builder request(String path, String token) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + BASE + path))
                .header("X-Forwarded-For", pinnedClient != null ? pinnedClient : nextClient());
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder;
    }

    private Response send(HttpRequest request, String method, String path) {
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            String bare = BASE + (path.contains("?") ? path.substring(0, path.indexOf('?')) : path);
            seen.computeIfAbsent(method + " " + bare, key -> Collections.synchronizedSet(new TreeSet<>())).add(response.statusCode());
            return new Response(response.statusCode(), response.body(), response.headers());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String nextClient() {
        return clientAddress(CLIENTS.incrementAndGet());
    }

    private static String clientAddress(int n) {
        return "198.51." + (n / 250) + "." + (n % 250 + 1);
    }

    private static void assertError(Response response, int status, String code) {
        assertThat(response.status()).as(response.body()).isEqualTo(status);
        assertThat(response.body()).isEqualTo("{\"error\":\"" + code + "\"}");
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    @SuppressWarnings("unchecked")
    private static List<String> properties(Map<String, Object> schemas, String name) {
        Map<String, Object> schema = (Map<String, Object>) schemas.get(name);
        return new ArrayList<>(((Map<String, Object>) schema.get("properties")).keySet());
    }

    private static Map<String, Object> openApi() throws Exception {
        try (Reader reader = Files.newBufferedReader(OPENAPI, StandardCharsets.UTF_8)) {
            return new Yaml().load(reader);
        }
    }

    private static String render(ILoggingEvent event) {
        StringBuilder line = new StringBuilder(event.getLoggerName()).append(' ').append(event.getFormattedMessage());
        event.getMDCPropertyMap().forEach((key, value) -> line.append(' ').append(key).append('=').append(value));
        if (event.getThrowableProxy() != null) {
            line.append(' ').append(ThrowableProxyUtil.asString(event.getThrowableProxy()));
        }
        return line.toString();
    }
}
