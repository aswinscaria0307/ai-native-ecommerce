package com.ainative.ecommerce.auth.api;

import java.util.Objects;
import java.util.UUID;

/**
 * The authenticated user, as resolved from a valid bearer token (data-model.md →
 * {@code AuthenticatedUser}; FR-004). It is the principal in the {@code SecurityContext}.
 *
 * <p>This is the auth module's public view of the current user: other modules depend on this
 * record, never on auth entities or repositories.
 *
 * @param userId    {@code users.id}
 * @param role      the account's role, determined from the token through the session lookup
 * @param sessionId {@code auth_sessions.id} of the session the token belongs to
 */
public record AuthenticatedUser(long userId, Role role, UUID sessionId) {

    public AuthenticatedUser {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(sessionId, "sessionId");
    }
}
