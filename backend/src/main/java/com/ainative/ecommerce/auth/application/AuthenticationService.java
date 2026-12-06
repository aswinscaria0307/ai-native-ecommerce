package com.ainative.ecommerce.auth.application;

import com.ainative.ecommerce.auth.api.Role;
import java.time.Instant;

/** The auth module's public service interface. */
public interface AuthenticationService {

    /** The outcome of a successful login. The raw token is returned once and never stored. */
    record LoginResult(String token, Instant expiresAt, Role role) {
    }

    LoginResult login(String email, String password, String clientIp);
}
