package com.nutritrack.bot.appapi;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.util.DisconnectedClientHelper;

/**
 * JSON errors of the app API. Nothing a client sent (query text, barcode) is written to the log here:
 * an unexpected failure is logged with its exception only.
 */
@RestControllerAdvice(basePackageClasses = AppApiExceptionHandler.class)
public class AppApiExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(AppApiExceptionHandler.class);

    @ExceptionHandler(AppApiException.class)
    ResponseEntity<AppDto.Error> api(AppApiException e) {
        return ResponseEntity.status(e.status()).body(e.body());
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<AppDto.Error> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(AppDto.Error.of("bad_request"));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<AppDto.Error> unexpected(Exception e) {
        if (DisconnectedClientHelper.isClientDisconnectedException(e)) {
            return null; // the app went away in the middle of a download: nothing to answer, nothing to report
        }
        if (e instanceof ErrorResponse framework) {
            // Spring's own request errors (unsupported media type, bad Range, ...) keep their status
            HttpStatusCode status = framework.getStatusCode();
            return ResponseEntity.status(status).headers(framework.getHeaders())
                    .body(AppDto.Error.of(status.is4xxClientError() ? "bad_request" : "server"));
        }
        logger.error("App API request failed", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(AppDto.Error.of("server"));
    }
}
