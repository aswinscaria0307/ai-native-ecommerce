package com.ainative.ecommerce.auth.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/**
 * Login request body (data-model.md → {@code LoginRequest}; contract schema {@code LoginRequest}).
 *
 * <p>The email is trimmed in the compact constructor, which runs during deserialization, before
 * Bean Validation checks the object, so the format and length checks see the trimmed value
 * (FR-001). The password is never trimmed or altered: an all-whitespace password passes
 * validation and fails later with the generic {@code 401}.
 *
 * @param email    trimmed; required, not blank, a well-formed email, at most 254 characters
 * @param password required, non-empty, at most 256 characters; used exactly as sent
 */
@Schema(name = "LoginRequest", requiredProperties = {"email", "password"})
public record LoginRequest(
        @Schema(type = "string", requiredMode = Schema.RequiredMode.REQUIRED, description = """
                Surrounding spaces are allowed. The server trims the value first, then requires \
                a well-formed email address of at most 254 characters, and lowercases it for \
                lookup. Example: " Jane@Shop.com " matches the account "jane@shop.com".""")
        @NotBlank @Email @Size(max = 254)
        String email,

        @Schema(type = "string", format = "password", minLength = 1, maxLength = 256,
                requiredMode = Schema.RequiredMode.REQUIRED, description = """
                Any non-empty string. Never trimmed or altered, so an all-whitespace password \
                fails with the generic 401, not a 400. Passwords longer than 72 UTF-8 bytes can \
                never match (a BCrypt limit), and they also get the generic 401.""")
        @NotEmpty @Size(max = 256)
        String password) {

    public LoginRequest {
        email = email == null ? null : email.trim();
    }

    /** Never prints the password (for example in logs or exception messages). */
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=<redacted>]";
    }
}
