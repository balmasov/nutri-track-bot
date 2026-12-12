package com.nutritrack.bot.appapi;

import org.springframework.http.HttpStatus;

/** An error of the app API, answered as {@code {"error":"<code>", ...}} with the given status. */
public class AppApiException extends RuntimeException {

    private final HttpStatus status;
    private final AppDto.Error body;

    public AppApiException(HttpStatus status, AppDto.Error body) {
        super(body.error());
        this.status = status;
        this.body = body;
    }

    public static AppApiException badRequest(String code) {
        return new AppApiException(HttpStatus.BAD_REQUEST, AppDto.Error.of(code));
    }

    public static AppApiException notFound() {
        return new AppApiException(HttpStatus.NOT_FOUND, AppDto.Error.of("not_found"));
    }

    public HttpStatus status() {
        return status;
    }

    public AppDto.Error body() {
        return body;
    }
}
