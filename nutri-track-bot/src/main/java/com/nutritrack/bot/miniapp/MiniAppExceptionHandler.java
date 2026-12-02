package com.nutritrack.bot.miniapp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/** JSON errors ({@code {"error":"<code>"}}) for the Mini App API; unexpected failures are logged, not leaked. */
@RestControllerAdvice(basePackageClasses = MiniAppExceptionHandler.class)
public class MiniAppExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(MiniAppExceptionHandler.class);

    @ExceptionHandler(MiniAppException.class)
    ResponseEntity<MiniAppDto.Error> api(MiniAppException e) {
        return ResponseEntity.status(e.status()).body(new MiniAppDto.Error(e.code()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, MissingServletRequestPartException.class})
    ResponseEntity<MiniAppDto.Error> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(new MiniAppDto.Error("bad_request"));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<MiniAppDto.Error> tooLarge(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(new MiniAppDto.Error("too_large"));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<MiniAppDto.Error> unexpected(Exception e) {
        logger.error("Mini App request failed", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new MiniAppDto.Error("server"));
    }
}
