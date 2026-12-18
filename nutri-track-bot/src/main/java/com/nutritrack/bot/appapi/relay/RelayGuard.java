package com.nutritrack.bot.appapi.relay;

import com.nutritrack.bot.appapi.AppApiGuard;
import com.nutritrack.bot.appapi.AppApiRateLimiter;
import com.nutritrack.bot.appapi.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Runs before every {@code /api/app/v1/relay/**} request (the food API's {@link AppApiGuard} does not: it
 * refuses bodies). In order: unknown path → 404; request size limit; the optional {@code X-App-Key} (as in the
 * food API); then either the per-address rate limit of the {@link RelayPublic} endpoints, or the bearer token
 * (its device goes into the request attribute {@link #DEVICE}) and the per-device rate limit. A request with a
 * missing or bad token also costs its address a token of the public bucket, so guessing is rate-limited too.
 * <p>
 * <b>Logging.</b> One access line per request: method, path <i>template</i>, status, latency. Never a body, a
 * header, a device id, a token, an invite id or the client address. The address is the key of an in-memory
 * bucket and nothing else.
 */
public class RelayGuard implements HandlerInterceptor {

    /** Request attribute: the device id of an authenticated request. */
    public static final String DEVICE = "com.nutritrack.bot.appapi.relay.RelayGuard.device";
    /**
     * Request attribute of a {@link RelayPublic} request: the caller's rate-limit key (address, IPv6 by /64), for
     * the per-day registration budget. Only ever a map key in memory; never logged or stored.
     */
    public static final String CLIENT = "com.nutritrack.bot.appapi.relay.RelayGuard.client";

    static final int MAX_QUERY_STRING = 256;

    private static final Logger accessLog = LoggerFactory.getLogger("com.nutritrack.bot.appapi.relay.access");
    private static final String STARTED = RelayGuard.class.getName() + ".started";
    private static final String BEARER = "Bearer ";

    /** Looks up the device of a bearer token; empty when the token is not valid (now). */
    @FunctionalInterface
    public interface Authenticator {
        Optional<String> deviceFor(String token);
    }

    private final String appKey;
    private final long maxRequestBytes;
    private final AppApiRateLimiter publicLimiter;
    private final AppApiRateLimiter deviceLimiter;
    private final Authenticator authenticator;

    public RelayGuard(String appKey, long maxRequestBytes, AppApiRateLimiter publicLimiter,
                      AppApiRateLimiter deviceLimiter, Authenticator authenticator) {
        this.appKey = appKey == null ? "" : appKey;
        this.maxRequestBytes = maxRequestBytes;
        this.publicLimiter = publicLimiter;
        this.deviceLimiter = deviceLimiter;
        this.authenticator = authenticator;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        request.setAttribute(STARTED, System.nanoTime());
        if (!(handler instanceof HandlerMethod method)) {
            return refuse(request, response, HttpStatus.NOT_FOUND, "not_found"); // no such relay endpoint
        }
        long length = request.getContentLengthLong();
        if (length > maxRequestBytes) {
            return refuse(request, response, HttpStatus.PAYLOAD_TOO_LARGE, "request_too_large");
        }
        if (length < 0 && request.getHeader(HttpHeaders.TRANSFER_ENCODING) != null) {
            // a body of unknown length cannot be checked before it is read
            return refuse(request, response, HttpStatus.LENGTH_REQUIRED, "length_required");
        }
        String query = request.getQueryString();
        if (query != null && query.length() > MAX_QUERY_STRING) {
            return refuse(request, response, HttpStatus.URI_TOO_LONG, "uri_too_long");
        }
        if (!appKey.isEmpty() && !appKey.equals(request.getHeader(AppApiGuard.APP_KEY_HEADER))) {
            return refuse(request, response, HttpStatus.UNAUTHORIZED, "app_key");
        }
        if (method.hasMethodAnnotation(RelayPublic.class)) {
            String client = clientKey(request);
            request.setAttribute(CLIENT, client);
            return limit(request, response, publicLimiter, client);
        }
        Optional<String> device = bearer(request.getHeader(HttpHeaders.AUTHORIZATION)).flatMap(authenticator::deviceFor);
        if (device.isEmpty()) {
            if (!limit(request, response, publicLimiter, clientKey(request))) {
                return false;
            }
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            return refuse(request, response, HttpStatus.UNAUTHORIZED, "unauthorized");
        }
        if (!limit(request, response, deviceLimiter, device.get())) {
            return false;
        }
        request.setAttribute(DEVICE, device.get());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        log(request, response.getStatus());
    }

    private boolean limit(HttpServletRequest request, HttpServletResponse response, AppApiRateLimiter limiter,
                          String key) throws IOException {
        long retryAfterSeconds = limiter.tryAcquire(key);
        if (retryAfterSeconds > 0) {
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
            return refuse(request, response, HttpStatus.TOO_MANY_REQUESTS, "rate_limited");
        }
        return true;
    }

    private static Optional<String> bearer(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            return Optional.empty();
        }
        String token = authorization.substring(BEARER.length()).strip();
        return token.isEmpty() ? Optional.empty() : Optional.of(token);
    }

    private static String clientKey(HttpServletRequest request) {
        return ClientIp.key(ClientIp.resolve(request.getRemoteAddr(), request.getHeader("X-Forwarded-For")));
    }

    private static boolean refuse(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
                                  String code) throws IOException {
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
