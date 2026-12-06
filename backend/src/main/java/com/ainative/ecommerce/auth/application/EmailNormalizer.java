package com.ainative.ecommerce.auth.application;

import java.util.Locale;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * The single place where emails are normalized (research.md R5). Login, rate limiting and
 * (later) registration all use it, so matching and per-email limits can't drift apart.
 *
 * <p>The result is the stored form of {@code users.email}, which the database enforces with
 * {@code CHECK (email = lower(btrim(email)))} (data-model.md).
 */
@Component
public class EmailNormalizer {

    /**
     * Trims surrounding whitespace, then lowercases with {@link Locale#ROOT}, so the result
     * doesn't depend on the server's default locale.
     */
    public String normalize(String email) {
        Objects.requireNonNull(email, "email");
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
