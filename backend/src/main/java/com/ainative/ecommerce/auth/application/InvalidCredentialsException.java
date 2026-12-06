package com.ainative.ecommerce.auth.application;

import com.ainative.ecommerce.common.error.ApiException;
import java.io.Serial;
import org.springframework.http.HttpStatus;

/**
 * The single generic login failure (contract response {@code AuthenticationFailed}). It is thrown
 * for an unknown email, a wrong password, a disabled account (with or without the correct
 * password) and an over-length password, so the response never reveals which one happened
 * (FR-002, FR-003, NFR-003).
 */
public class InvalidCredentialsException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    public InvalidCredentialsException() {
        super(HttpStatus.UNAUTHORIZED, "Unauthorized", "Invalid email or password.");
    }
}
