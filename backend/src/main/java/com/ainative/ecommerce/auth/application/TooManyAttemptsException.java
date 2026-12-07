package com.ainative.ecommerce.auth.application;

import com.ainative.ecommerce.common.error.ApiException;
import java.io.Serial;
import org.springframework.http.HttpStatus;

/**
 * The single generic rate-limit rejection (contract response {@code TooManyAttempts}; FR-006).
 * The body is the same whichever limit fired and whether or not the email is registered
 * (NFR-003). There is no {@code Retry-After} header, because the spec doesn't ask for one.
 */
public class TooManyAttemptsException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TooManyAttemptsException() {
        super(HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests", "Too many attempts. Please try again later.");
    }
}
