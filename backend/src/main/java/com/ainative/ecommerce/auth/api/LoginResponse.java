package com.ainative.ecommerce.auth.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * Successful login response (data-model.md → {@code LoginResponse}; contract schema
 * {@code LoginResponse}). Carries no password hash, token hash or entity (constitution §V).
 */
@Schema(name = "LoginResponse", requiredProperties = {"token", "tokenType", "expiresAt", "role"})
public record LoginResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Opaque bearer token (base64url, 43 characters). Send it as `Authorization: Bearer <token>`.")
        String token,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {LoginResponse.BEARER})
        String tokenType,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, type = "string", format = "date-time",
                description = "Absolute expiry time (UTC), 8 hours after issue. There is no refresh.")
        Instant expiresAt,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Role role) {

    public static final String BEARER = "Bearer";

    public static LoginResponse bearer(String token, Instant expiresAt, Role role) {
        return new LoginResponse(token, BEARER, expiresAt, role);
    }

    /** Never prints the token. */
    @Override
    public String toString() {
        return "LoginResponse[token=<redacted>, tokenType=" + tokenType + ", expiresAt=" + expiresAt + ", role=" + role + "]";
    }
}
