package com.ainative.ecommerce.auth.unit;

import static org.assertj.core.api.Assertions.assertThat;

import com.ainative.ecommerce.auth.application.SessionTokenService;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** research.md R1; ADR-002: 32 SecureRandom bytes as base64url (no padding), SHA-256 hex hash. */
class SessionTokenServiceTest {

    private static final int TOKEN_LENGTH = 43;

    private final SessionTokenService service = new SessionTokenService();

    @Test
    void generatesA43CharacterBase64UrlTokenWithoutPadding() {
        String token = service.generateToken();

        assertThat(token).hasSize(TOKEN_LENGTH).matches("[A-Za-z0-9_-]{43}");
    }

    @Test
    void tokenEncodes32Bytes() {
        byte[] decoded = Base64.getUrlDecoder().decode(service.generateToken());

        assertThat(decoded).hasSize(32);
    }

    @Test
    void tokensAreUniqueAcrossCalls() {
        int count = 10_000;
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < count; i++) {
            tokens.add(service.generateToken());
        }

        assertThat(tokens).hasSize(count);
    }

    @Test
    void hashIs64CharacterLowercaseHex() {
        String hash = service.hash(service.generateToken());

        assertThat(hash).hasSize(64).matches("[0-9a-f]{64}");
    }

    @Test
    void hashIsSha256OfTheUtf8Token() {
        // FIPS 180-2 test vector: SHA-256("abc").
        assertThat(service.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void hashIsDeterministicAndDiffersPerToken() {
        String token = service.generateToken();
        String other = service.generateToken();

        assertThat(service.hash(token)).isEqualTo(service.hash(token));
        assertThat(service.hash(token)).isNotEqualTo(service.hash(other));
    }

    @Test
    void hashNeverContainsTheRawToken() {
        String token = service.generateToken();

        assertThat(service.hash(token)).doesNotContain(token);
    }
}
