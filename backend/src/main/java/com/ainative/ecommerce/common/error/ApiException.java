package com.ainative.ecommerce.common.error;

import java.io.Serial;
import java.util.Objects;
import org.springframework.http.HttpStatus;

/**
 * Base type for every API error a business module signals (architecture §9; research.md R9).
 *
 * <p>A module extends this class with its own exception, for example a {@code 401} for invalid
 * credentials. {@link GlobalExceptionHandler} turns it into an RFC 9457 Problem Details response
 * from the status, title and detail carried here, so shared code never needs to know
 * feature-module classes.
 *
 * <p>The detail is sent to clients: it must not contain internal details or secrets.
 */
public abstract class ApiException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final HttpStatus status;
    private final String title;
    private final String detail;

    protected ApiException(HttpStatus status, String title, String detail) {
        super(detail);
        this.status = Objects.requireNonNull(status, "status");
        this.title = Objects.requireNonNull(title, "title");
        this.detail = Objects.requireNonNull(detail, "detail");
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getTitle() {
        return title;
    }

    public String getDetail() {
        return detail;
    }
}
