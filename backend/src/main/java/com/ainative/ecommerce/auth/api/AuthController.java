package com.ainative.ecommerce.auth.api;

import com.ainative.ecommerce.auth.api.AuthenticationService.LoginResult;
import com.ainative.ecommerce.common.web.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentication endpoints (contract {@code contracts/auth-api.yaml}). HTTP concerns only:
 * validation, status codes and headers. Business logic is in {@link AuthenticationService}.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {

    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;
    private static final String PROBLEM_DETAIL = "#/components/schemas/ProblemDetail";
    private static final String VALIDATION_PROBLEM_DETAIL = "#/components/schemas/ValidationProblemDetail";

    private final AuthenticationService authenticationService;
    private final ClientIpResolver clientIpResolver;

    public AuthController(AuthenticationService authenticationService, ClientIpResolver clientIpResolver) {
        this.authenticationService = authenticationService;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "login",
            summary = "Authenticate with email and password and receive a bearer token.",
            description = """
                    The email is matched case-insensitively, ignoring leading and trailing spaces (FR-001). \
                    Every authentication failure returns the same 401 response.""")
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Authentication succeeded.",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", allowableValues = "no-store")),
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = LoginResponse.class)))
    @ApiResponse(responseCode = "400", description = "The request body is missing, malformed, or fails validation.",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = VALIDATION_PROBLEM_DETAIL)))
    @ApiResponse(responseCode = "401", description = """
            Generic authentication failure, identical for an unknown email, a wrong password, a disabled \
            account and an over-length password.""",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM_DETAIL)))
    @ApiResponse(responseCode = "429", description = "Too many failed attempts for this email and IP address, or for this IP address.",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM_DETAIL)))
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        // The client IP honours X-Forwarded-For only from trusted proxies (R8).
        LoginResult result = authenticationService.login(request.email(), request.password(),
                clientIpResolver.resolve(httpRequest));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(LoginResponse.bearer(result.token(), result.expiresAt(), result.role()));
    }

    @PostMapping("/logout")
    @Operation(operationId = "logout", summary = "End the current session.", description = """
            Revokes only the session tied to the presented token. The server rejects that token \
            immediately after this call. The user's other sessions stay valid (FR-005).""")
    @SecurityRequirement(name = AuthOpenApiConfig.BEARER_AUTH)
    @ApiResponse(responseCode = "204", description = "The session was revoked. No content.")
    @ApiResponse(responseCode = "401", description = """
            The bearer token is missing, malformed, unknown, expired (8 hours after issue), or revoked, \
            or belongs to an account that has since been disabled (FR-003).""",
            headers = @Header(name = "WWW-Authenticate", schema = @Schema(type = "string", example = "Bearer")),
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM_DETAIL)))
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AuthenticatedUser user) {
        // Only reached with a valid token: the security filter chain answers everything else with 401.
        authenticationService.logout(user.sessionId());
        return ResponseEntity.noContent().build();
    }
}
