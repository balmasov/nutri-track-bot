package com.nutritrack.bot.appapi.relay;

import com.nutritrack.bot.appapi.AppApiRateLimiter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class RelayGuardTest {

    private static final String TOKEN = "dG9rZW4tb2YtdGhlLWNvYWNoLWRldmljZS0xMjM0NTY";
    private static final String DEVICE = "MFRGGZDFMZTWQ2LKNNWG23TPOA";
    private static final String ADDRESS = "203.0.113.7";

    /** Stands in for RelayController. */
    static class Endpoints {
        @RelayPublic
        public void open() {
        }

        public void authenticated() {
        }
    }

    private final List<String> lookedUp = new ArrayList<>();

    private RelayGuard guard(String appKey, int publicBurst, int deviceBurst) {
        return new RelayGuard(appKey, 1000, new AppApiRateLimiter(60, publicBurst, 100),
                new AppApiRateLimiter(60, deviceBurst, 100), token -> {
            lookedUp.add(token);
            return TOKEN.equals(token) ? Optional.of(DEVICE) : Optional.empty();
        });
    }

    private static HandlerMethod handler(String name) throws NoSuchMethodException {
        return new HandlerMethod(new Endpoints(), Endpoints.class.getMethod(name));
    }

    private static MockHttpServletRequest post(String template) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", template);
        request.setRemoteAddr(ADDRESS);
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, template);
        request.setContentType("application/json");
        request.setContent("{\"deviceId\":\"x\"}".getBytes(StandardCharsets.UTF_8));
        return request;
    }

    private static MockHttpServletRequest withToken(String token) {
        MockHttpServletRequest request = post("/api/app/v1/relay/messages");
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }

    @Test
    void aPublicCallWithABodyPasses() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(guard("", 5, 5).preHandle(post("/api/app/v1/relay/devices"), response, handler("open"))).isTrue();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEmpty();
        assertThat(lookedUp).isEmpty(); // no token is looked at on a public endpoint
    }

    @Test
    void aValidTokenPutsTheDeviceIntoTheRequest() throws Exception {
        MockHttpServletRequest request = withToken(TOKEN);

        assertThat(guard("", 5, 5).preHandle(request, new MockHttpServletResponse(), handler("authenticated"))).isTrue();

        assertThat(request.getAttribute(RelayGuard.DEVICE)).isEqualTo(DEVICE);
    }

    @Test
    void aMissingOrBadTokenIs401() throws Exception {
        RelayGuard guard = guard("", 5, 5);
        for (MockHttpServletRequest request : List.of(post("/api/app/v1/relay/messages"), withToken("nope"),
                basic())) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            assertThat(guard.preHandle(request, response, handler("authenticated"))).isFalse();
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"unauthorized\"}");
            assertThat(response.getHeader("WWW-Authenticate")).isEqualTo("Bearer");
            assertThat(request.getAttribute(RelayGuard.DEVICE)).isNull();
        }
        assertThat(lookedUp).containsExactly("nope");
    }

    @Test
    void badTokensCostTheAddressItsPublicBudget() throws Exception {
        RelayGuard guard = guard("", 2, 5);
        guard.preHandle(withToken("guess1"), new MockHttpServletResponse(), handler("authenticated"));
        guard.preHandle(withToken("guess2"), new MockHttpServletResponse(), handler("authenticated"));

        MockHttpServletResponse limited = new MockHttpServletResponse();
        assertThat(guard.preHandle(withToken("guess3"), limited, handler("authenticated"))).isFalse();
        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(limited.getHeader("Retry-After")).isEqualTo("1");
        // ... and the address's public calls with it
        assertThat(guard.preHandle(post("/api/app/v1/relay/devices"), new MockHttpServletResponse(), handler("open")))
                .isFalse();
        // a valid token is limited per device, not per address
        assertThat(guard.preHandle(withToken(TOKEN), new MockHttpServletResponse(), handler("authenticated"))).isTrue();
    }

    @Test
    void publicCallsAreLimitedPerAddress() throws Exception {
        RelayGuard guard = guard("", 2, 5);
        assertThat(guard.preHandle(post("/api/app/v1/relay/auth/challenge"), new MockHttpServletResponse(), handler("open"))).isTrue();
        assertThat(guard.preHandle(post("/api/app/v1/relay/auth/challenge"), new MockHttpServletResponse(), handler("open"))).isTrue();

        MockHttpServletResponse limited = new MockHttpServletResponse();
        assertThat(guard.preHandle(post("/api/app/v1/relay/auth/challenge"), limited, handler("open"))).isFalse();
        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(limited.getContentAsString()).isEqualTo("{\"error\":\"rate_limited\"}");
        assertThat(limited.getHeader("Retry-After")).isEqualTo("1");

        MockHttpServletRequest other = post("/api/app/v1/relay/auth/challenge");
        other.setRemoteAddr("203.0.113.8");
        assertThat(guard.preHandle(other, new MockHttpServletResponse(), handler("open"))).isTrue();
    }

    @Test
    void authenticatedCallsAreLimitedPerDevice() throws Exception {
        RelayGuard guard = guard("", 5, 2);
        assertThat(guard.preHandle(withToken(TOKEN), new MockHttpServletResponse(), handler("authenticated"))).isTrue();
        assertThat(guard.preHandle(withToken(TOKEN), new MockHttpServletResponse(), handler("authenticated"))).isTrue();

        MockHttpServletRequest third = withToken(TOKEN);
        third.setRemoteAddr("198.51.100.9"); // another network does not help: the budget is the device's
        MockHttpServletResponse limited = new MockHttpServletResponse();
        assertThat(guard.preHandle(third, limited, handler("authenticated"))).isFalse();
        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(third.getAttribute(RelayGuard.DEVICE)).isNull();
        // the address's public budget is untouched
        assertThat(guard.preHandle(post("/api/app/v1/relay/devices"), new MockHttpServletResponse(), handler("open"))).isTrue();
    }

    @Test
    void oversizedAndUnmeasuredBodiesAreRefusedBeforeAnythingElse() throws Exception {
        RelayGuard guard = guard("", 5, 5);
        MockHttpServletRequest big = withToken(TOKEN);
        big.setContent(new byte[1001]);
        MockHttpServletResponse tooLarge = new MockHttpServletResponse();
        assertThat(guard.preHandle(big, tooLarge, handler("authenticated"))).isFalse();
        assertThat(tooLarge.getStatus()).isEqualTo(413);
        assertThat(tooLarge.getContentAsString()).isEqualTo("{\"error\":\"request_too_large\"}");
        assertThat(lookedUp).isEmpty();

        MockHttpServletRequest limit = withToken(TOKEN);
        limit.setContent(new byte[1000]);
        assertThat(guard.preHandle(limit, new MockHttpServletResponse(), handler("authenticated"))).isTrue();

        MockHttpServletRequest chunked = new MockHttpServletRequest("POST", "/api/app/v1/relay/messages");
        chunked.addHeader("Transfer-Encoding", "chunked");
        MockHttpServletResponse lengthRequired = new MockHttpServletResponse();
        assertThat(guard.preHandle(chunked, lengthRequired, handler("authenticated"))).isFalse();
        assertThat(lengthRequired.getStatus()).isEqualTo(411);
        assertThat(lengthRequired.getContentAsString()).isEqualTo("{\"error\":\"length_required\"}");
    }

    @Test
    void anOverlongQueryStringIsRefused() throws Exception {
        MockHttpServletRequest request = withToken(TOKEN);
        request.setQueryString("after=" + "1".repeat(RelayGuard.MAX_QUERY_STRING));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(guard("", 5, 5).preHandle(request, response, handler("authenticated"))).isFalse();
        assertThat(response.getStatus()).isEqualTo(414);
    }

    @Test
    void anUnknownRelayPathIsAJson404() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(guard("", 5, 5).preHandle(post("/api/app/v1/relay/nothing"), response, new Object())).isFalse();

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"not_found\"}");
    }

    @Test
    void theAppKeyIsCheckedAsInTheFoodApi() throws Exception {
        RelayGuard keyed = guard("app-2026", 5, 5);
        MockHttpServletResponse missing = new MockHttpServletResponse();
        assertThat(keyed.preHandle(withToken(TOKEN), missing, handler("authenticated"))).isFalse();
        assertThat(missing.getStatus()).isEqualTo(401);
        assertThat(missing.getContentAsString()).isEqualTo("{\"error\":\"app_key\"}");

        MockHttpServletRequest right = withToken(TOKEN);
        right.addHeader("X-App-Key", "app-2026");
        assertThat(keyed.preHandle(right, new MockHttpServletResponse(), handler("authenticated"))).isTrue();

        // not configured: the header is not looked at
        MockHttpServletRequest any = withToken(TOKEN);
        any.addHeader("X-App-Key", "whatever");
        assertThat(guard("", 5, 5).preHandle(any, new MockHttpServletResponse(), handler("authenticated"))).isTrue();
    }

    @Test
    void theAccessLogHasThePathTemplateStatusAndLatencyOnly(CapturedOutput output) throws Exception {
        RelayGuard guard = guard("", 5, 5);
        MockHttpServletRequest served = new MockHttpServletRequest("GET", "/api/app/v1/relay/devices/" + DEVICE);
        served.setRemoteAddr(ADDRESS);
        served.setQueryString("note=secretquerytext");
        served.addHeader("Authorization", "Bearer " + TOKEN);
        served.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/app/v1/relay/devices/{deviceId}");
        MockHttpServletResponse ok = new MockHttpServletResponse();
        assertThat(guard.preHandle(served, ok, handler("authenticated"))).isTrue();
        guard.afterCompletion(served, ok, handler("authenticated"), null);

        guard.preHandle(withToken("wrong-token-value"), new MockHttpServletResponse(), handler("authenticated"));

        assertThat(output.getAll()).containsPattern("relay\\.access.* GET /api/app/v1/relay/devices/\\{deviceId} 200 \\d+ ms");
        assertThat(output.getAll()).containsPattern("POST /api/app/v1/relay/messages 401 \\d+ ms");
        assertThat(output.getAll()).doesNotContain(DEVICE, TOKEN, "wrong-token-value", "secretquerytext", ADDRESS, "deviceId\":");
    }

    private static MockHttpServletRequest basic() {
        MockHttpServletRequest request = post("/api/app/v1/relay/messages");
        request.addHeader("Authorization", "Basic dXNlcjpwYXNz");
        return request;
    }
}
