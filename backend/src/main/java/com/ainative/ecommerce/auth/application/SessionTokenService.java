package com.ainative.ecommerce.auth.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Generates opaque session tokens and computes the hash stored in
 * {@code auth_sessions.token_hash} (research.md R1; ADR-002).
 *
 * <p>The raw token is returned to the client once and is never stored or logged.
 */
@Component
public class SessionTokenService {

    private static final int TOKEN_BYTES = 32;
    private static final Base64.Encoder TOKEN_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final HexFormat HEX = HexFormat.of();

    private final SecureRandom secureRandom = new SecureRandom();

    /** Returns 32 random bytes from {@link SecureRandom}, base64url-encoded without padding (43 characters). */
    public String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return TOKEN_ENCODER.encodeToString(bytes);
    }

    /** Returns the lowercase hex SHA-256 hash (64 characters) of the token's UTF-8 bytes. */
    public String hash(String rawToken) {
        Objects.requireNonNull(rawToken, "rawToken");
        return HEX.formatHex(sha256().digest(rawToken.getBytes(StandardCharsets.UTF_8)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            // Every Java platform is required to support SHA-256.
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
