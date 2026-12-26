package com.erg.ergspringboot.exception;

import java.util.OptionalLong;
import org.springframework.http.HttpStatus;

public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String title;

    protected ApiException(HttpStatus status, String code, String title, String message) {
        super(message);
        this.status = status;
        this.code = code;
        this.title = title;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public String getTitle() {
        return title;
    }

    /** Seconds the caller should wait, sent as Retry-After; empty when waiting does not help. */
    public OptionalLong retryAfterSeconds() {
        return OptionalLong.empty();
    }
}
