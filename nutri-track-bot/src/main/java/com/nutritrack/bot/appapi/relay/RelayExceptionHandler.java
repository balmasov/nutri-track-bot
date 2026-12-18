package com.nutritrack.bot.appapi.relay;

import com.nutritrack.bot.appapi.AppApiException;
import com.nutritrack.bot.appapi.AppDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.util.DisconnectedClientHelper;

/**
 * JSON errors of the relay, {@code {"error":"<code>"}}. Ahead of the food API's handler, because a relay request
 * has a body: a parse error's message quotes the body, and a database error's message can quote a key value
 * (a device or invite id). So nothing here logs an exception message: an unexpected failure is logged with its
 * class and the place it was thrown only.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackageClasses = RelayExceptionHandler.class)
public class RelayExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(RelayExceptionHandler.class);

    @ExceptionHandler(AppApiException.class)
    ResponseEntity<AppDto.Error> api(AppApiException e) {
        if (e instanceof RelayRateLimited limited) {
            return ResponseEntity.status(e.status())
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(limited.retryAfterSeconds())).body(e.body());
        }
        return ResponseEntity.status(e.status()).body(e.body());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class})
    ResponseEntity<AppDto.Error> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(AppDto.Error.of("bad_request"));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<AppDto.Error> unexpected(Exception e) {
        if (DisconnectedClientHelper.isClientDisconnectedException(e)) {
            return null;
        }
        if (e instanceof ServletRequestBindingException) {
            // e.g. a missing request attribute: the guard did not run; never expected
            logger.error("Relay request without its guard: {}", e.getClass().getName());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(AppDto.Error.of("unauthorized"));
        }
        if (e instanceof ErrorResponse framework) {
            HttpStatusCode status = framework.getStatusCode();
            return ResponseEntity.status(status).headers(framework.getHeaders())
                    .body(AppDto.Error.of(status.is4xxClientError() ? "bad_request" : "server"));
        }
        logger.error("Relay request failed: {} at {}", e.getClass().getName(), where(e));
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(AppDto.Error.of("server"));
    }

    /** The innermost frame of our own code (else the top frame): where it went wrong, without any message. */
    static String where(Throwable e) {
        StackTraceElement[] trace = e.getStackTrace();
        for (StackTraceElement frame : trace) {
            if (frame.getClassName().startsWith("com.nutritrack.")) {
                return frame.toString();
            }
        }
        return trace.length > 0 ? trace[0].toString() : "?";
    }
}
