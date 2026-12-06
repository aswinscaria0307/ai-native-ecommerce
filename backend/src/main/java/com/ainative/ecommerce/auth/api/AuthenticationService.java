package com.ainative.ecommerce.auth.api;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * The auth module's public service interface (plan.md Approval Record #14). Other modules and
 * the web layer use it; the implementation is {@code auth.application.AuthenticationServiceImpl}.
 */
public interface AuthenticationService {

    /** The outcome of a successful login. The raw token is returned once and never stored. */
    record LoginResult(String token, Instant expiresAt, Role role) {
    }

    LoginResult login(String email, String password, String clientIp);

    Optional<AuthenticatedUser> authenticate(String rawToken);

    void logout(UUID sessionId);
}
