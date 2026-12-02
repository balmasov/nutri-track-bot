package com.nutritrack.bot.miniapp;

import org.springframework.http.HttpStatus;

/** An API error with its HTTP status and a stable code the SPA translates ({@code miniapp_error_<code>}). */
public class MiniAppException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public MiniAppException(HttpStatus status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }

    public static MiniAppException notFound() {
        return new MiniAppException(HttpStatus.NOT_FOUND, "not_found");
    }

    public static MiniAppException badRequest(String code) {
        return new MiniAppException(HttpStatus.BAD_REQUEST, code);
    }

    public static MiniAppException conflict(String code) {
        return new MiniAppException(HttpStatus.CONFLICT, code);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
