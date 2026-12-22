package com.nutritrack.bot.appapi;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Runs before every {@code /api/app/**} request except the coach relay ({@code /api/app/v1/relay/**}, which has
 * its own {@code RelayGuard}): the access log line, request size limits, the optional app key and the per-client
 * rate limit.
 * <p>
 * <b>Privacy.</b> The app sends no user, device or account id and none is looked for. The access log line
 * holds only the method, the path <i>template</i> (e.g. {@code /api/app/v1/barcodes/{gtin}}), the status
 * and the latency: never the query string, a barcode, the client address or a header. The client address
 * is used as the key of an in-memory rate-limit bucket and nothing else.
 */
public class AppApiGuard implements HandlerInterceptor {

    public static final String APP_KEY_HEADER = "X-App-Key";

    /** Longest query string accepted (the longest valid search is far shorter). */
    static final int MAX_QUERY_STRING = 2048;

    private static final Logger accessLog = LoggerFactory.getLogger("com.nutritrack.bot.appapi.access");
    private static final String STARTED = AppApiGuard.class.getName() + ".started";

    private final String appKey;
    private final AppApiRateLimiter limiter;

    public AppApiGuard(String appKey, AppApiRateLimiter limiter) {
        this.appKey = appKey;
        this.limiter = limiter;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        request.setAttribute(STARTED, System.nanoTime());
        if (request.getContentLengthLong() > 0 || request.getHeader(HttpHeaders.TRANSFER_ENCODING) != null) {
            return refuse(request, response, HttpStatus.PAYLOAD_TOO_LARGE, "body_not_allowed");
        }
        String query = request.getQueryString();
        if (query != null && query.length() > MAX_QUERY_STRING) {
            return refuse(request, response, HttpStatus.URI_TOO_LONG, "uri_too_long");
        }
        // The status answers without the key: an app whose key is no longer accepted must still learn that it is too old.
        if (!appKey.isEmpty() && !AppStatusController.PATH.equals(request.getRequestURI())
                && !appKey.equals(request.getHeader(APP_KEY_HEADER))) {
            return refuse(request, response, HttpStatus.UNAUTHORIZED, "app_key");
        }
        String client = ClientIp.key(ClientIp.resolve(request.getRemoteAddr(), request.getHeader("X-Forwarded-For")));
        long retryAfterSeconds = limiter.tryAcquire(client);
        if (retryAfterSeconds > 0) {
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
            return refuse(request, response, HttpStatus.TOO_MANY_REQUESTS, "rate_limited");
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        log(request, response.getStatus());
    }

    private boolean refuse(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String code)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"error\":\"" + code + "\"}");
        // afterCompletion is not called for the interceptor that stops the request
        log(request, status.value());
        return false;
    }

    private static void log(HttpServletRequest request, int status) {
        Object started = request.getAttribute(STARTED);
        long millis = started instanceof Long nanos ? (System.nanoTime() - nanos) / 1_000_000 : -1;
        Object template = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        accessLog.info("{} {} {} {} ms", request.getMethod(), template == null ? "-" : template, status, millis);
    }
}
