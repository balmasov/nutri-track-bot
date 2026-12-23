package com.nutritrack.bot.appapi;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class AppApiGuardTest {

    private static final Object HANDLER = new Object();
    private static final String SEARCH = "/api/app/v1/foods/search";

    private static AppApiGuard guard(String appKey, int burst) {
        return new AppApiGuard(appKey, new AppApiRateLimiter(60, burst, 100));
    }

    private static MockHttpServletRequest get(String path, String template) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setRemoteAddr("203.0.113.7");
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, template);
        return request;
    }

    private static MockHttpServletRequest search() {
        MockHttpServletRequest request = get(SEARCH, SEARCH);
        request.setQueryString("q=rice");
        return request;
    }

    @Test
    void aPlainGetPasses() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(guard("", 5).preHandle(search(), response, HANDLER)).isTrue();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEmpty();
        assertThat(response.getHeaderNames()).isEmpty();
    }

    @Test
    void aRequestWithABodyIsRefused() throws Exception {
        MockHttpServletRequest withBody = search();
        withBody.setContent("{\"user\":1}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(guard("", 5).preHandle(withBody, response, HANDLER)).isFalse();
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"body_not_allowed\"}");
        assertThat(response.getContentType()).startsWith("application/json");

        // a body of unknown length (chunked) is refused as well
        MockHttpServletRequest chunked = search();
        chunked.addHeader("Transfer-Encoding", "chunked");
        MockHttpServletResponse second = new MockHttpServletResponse();
        assertThat(guard("", 5).preHandle(chunked, second, HANDLER)).isFalse();
        assertThat(second.getStatus()).isEqualTo(413);

        // an empty body is no body
        MockHttpServletRequest empty = search();
        empty.setContent(new byte[0]);
        assertThat(guard("", 5).preHandle(empty, new MockHttpServletResponse(), HANDLER)).isTrue();
    }

    @Test
    void anOverlongQueryStringIsRefused() throws Exception {
        AppApiGuard guard = guard("", 5);
        MockHttpServletRequest longest = search();
        longest.setQueryString("q=" + "r".repeat(AppApiGuard.MAX_QUERY_STRING - 2));
        assertThat(guard.preHandle(longest, new MockHttpServletResponse(), HANDLER)).isTrue();

        MockHttpServletRequest tooLong = search();
        tooLong.setQueryString("q=" + "r".repeat(AppApiGuard.MAX_QUERY_STRING - 1));
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(guard.preHandle(tooLong, response, HANDLER)).isFalse();
        assertThat(response.getStatus()).isEqualTo(414);
        assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"uri_too_long\"}");
    }

    @Test
    void theAppKeyIsCheckedOnlyWhenOneIsConfigured() throws Exception {
        // off by default: the header is not looked at
        MockHttpServletRequest anyKey = search();
        anyKey.addHeader(AppApiGuard.APP_KEY_HEADER, "whatever");
        assertThat(guard("", 5).preHandle(anyKey, new MockHttpServletResponse(), HANDLER)).isTrue();

        AppApiGuard keyed = guard("app-2026", 5);
        MockHttpServletResponse missing = new MockHttpServletResponse();
        assertThat(keyed.preHandle(search(), missing, HANDLER)).isFalse();
        assertThat(missing.getStatus()).isEqualTo(401);
        assertThat(missing.getContentAsString()).isEqualTo("{\"error\":\"app_key\"}");
        // the key is a filter, not a login: no challenge is sent
        assertThat(missing.getHeader("WWW-Authenticate")).isNull();

        MockHttpServletRequest wrong = search();
        wrong.addHeader(AppApiGuard.APP_KEY_HEADER, "app-2025");
        MockHttpServletResponse refused = new MockHttpServletResponse();
        assertThat(keyed.preHandle(wrong, refused, HANDLER)).isFalse();
        assertThat(refused.getStatus()).isEqualTo(401);

        MockHttpServletRequest right = search();
        right.addHeader(AppApiGuard.APP_KEY_HEADER, "app-2026");
        assertThat(keyed.preHandle(right, new MockHttpServletResponse(), HANDLER)).isTrue();
    }

    @Test
    void theStatusAnswersWithoutTheAppKeySoAnOldAppLearnsToUpdate() throws Exception {
        AppApiGuard keyed = guard("app-2026", 1);
        MockHttpServletRequest status = get("/api/app/v1/status", "/api/app/v1/status");
        assertThat(keyed.preHandle(status, new MockHttpServletResponse(), HANDLER)).isTrue();

        // it still counts against the client's request budget
        MockHttpServletResponse limited = new MockHttpServletResponse();
        assertThat(keyed.preHandle(status, limited, HANDLER)).isFalse();
        assertThat(limited.getStatus()).isEqualTo(429);
    }

    @Test
    void overTheLimitTheAnswerIs429WithRetryAfter() throws Exception {
        AppApiGuard guard = guard("", 2);
        assertThat(guard.preHandle(search(), new MockHttpServletResponse(), HANDLER)).isTrue();
        assertThat(guard.preHandle(search(), new MockHttpServletResponse(), HANDLER)).isTrue();

        MockHttpServletResponse limited = new MockHttpServletResponse();
        assertThat(guard.preHandle(search(), limited, HANDLER)).isFalse();
        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(limited.getHeader("Retry-After")).isEqualTo("1"); // 60 per minute: one second to the next token
        assertThat(limited.getContentAsString()).isEqualTo("{\"error\":\"rate_limited\"}");

        // the budget is per client address
        MockHttpServletRequest other = search();
        other.setRemoteAddr("203.0.113.8");
        assertThat(guard.preHandle(other, new MockHttpServletResponse(), HANDLER)).isTrue();
    }

    @Test
    void behindTheReverseProxyTheForwardedAddressIsTheClient() throws Exception {
        AppApiGuard guard = guard("", 1);
        assertThat(guard.preHandle(viaProxy("198.51.100.1"), new MockHttpServletResponse(), HANDLER)).isTrue();
        assertThat(guard.preHandle(viaProxy("198.51.100.2"), new MockHttpServletResponse(), HANDLER)).isTrue();
        assertThat(guard.preHandle(viaProxy("198.51.100.1"), new MockHttpServletResponse(), HANDLER)).isFalse();

        // a client that connects directly cannot pick its own bucket with the header
        AppApiGuard direct = guard("", 1);
        MockHttpServletRequest first = search();
        first.addHeader("X-Forwarded-For", "198.51.100.1");
        MockHttpServletRequest second = search();
        second.addHeader("X-Forwarded-For", "198.51.100.2");
        assertThat(direct.preHandle(first, new MockHttpServletResponse(), HANDLER)).isTrue();
        assertThat(direct.preHandle(second, new MockHttpServletResponse(), HANDLER)).isFalse();
    }

    @Test
    void theAccessLogHasThePathTemplateStatusAndLatencyOnly(CapturedOutput output) throws Exception {
        AppApiGuard guard = guard("", 1);
        MockHttpServletRequest served = get("/api/app/v1/barcodes/041143051603", "/api/app/v1/barcodes/{gtin}");
        served.setQueryString("note=secretquerytext");
        MockHttpServletResponse ok = new MockHttpServletResponse();
        assertThat(guard.preHandle(served, ok, HANDLER)).isTrue();
        guard.afterCompletion(served, ok, HANDLER, null);

        MockHttpServletRequest refused = get("/api/app/v1/barcodes/041143051603", "/api/app/v1/barcodes/{gtin}");
        guard.preHandle(refused, new MockHttpServletResponse(), HANDLER);

        assertThat(output.getAll()).containsPattern("GET /api/app/v1/barcodes/\\{gtin} 200 \\d+ ms");
        assertThat(output.getAll()).containsPattern("GET /api/app/v1/barcodes/\\{gtin} 429 \\d+ ms");
        assertThat(output.getAll()).doesNotContain("041143051603", "secretquerytext", "203.0.113.7");
    }

    private static MockHttpServletRequest viaProxy(String forwardedFor) {
        MockHttpServletRequest request = search();
        request.setRemoteAddr("172.18.0.5"); // the reverse proxy on the compose network
        request.addHeader("X-Forwarded-For", forwardedFor);
        return request;
    }
}
