package com.ainative.ecommerce.auth.api;

import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Keeps the generated OpenAPI document in line with the auth contract
 * ({@code contracts/auth-api.yaml}; tasks.md T026, T027).
 */
@Configuration(proxyBeanMethods = false)
@SecurityScheme(name = AuthOpenApiConfig.BEARER_AUTH, type = SecuritySchemeType.HTTP, scheme = "bearer",
        description = "Opaque session token returned by `POST /auth/login`.")
public class AuthOpenApiConfig {

    /** The contract's security scheme for endpoints that need a bearer token. */
    public static final String BEARER_AUTH = "bearerAuth";

    /**
     * Adjusts two {@code LoginRequest} properties that swagger-core derives from Bean Validation
     * annotations after any per-property customizer has run, so this works on the finished
     * document:
     * <ul>
     *   <li>{@code email} is validated with {@code @Email} and {@code @Size(max = 254)} after
     *       trimming, but clients may send surrounding spaces. The contract has no
     *       {@code format} and no {@code maxLength}, so both are removed.</li>
     *   <li>{@code password} uses {@code @NotEmpty @Size(max = 256)}; {@code @Size}'s default
     *       {@code min = 0} would be published as {@code minLength: 0}. {@code @NotEmpty}
     *       already requires one character, so the contract's {@code minLength: 1} is set
     *       here instead of adding {@code @Size(min = 1)}, which would report an empty
     *       password twice.</li>
     * </ul>
     */
    @Bean
    public OpenApiCustomizer loginRequestSchema() {
        return openApi -> {
            if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
                return;
            }
            Schema<?> loginRequest = openApi.getComponents().getSchemas().get("LoginRequest");
            if (loginRequest == null || loginRequest.getProperties() == null) {
                return;
            }
            Schema<?> email = loginRequest.getProperties().get("email");
            if (email != null) {
                email.setFormat(null);
                email.setMaxLength(null);
            }
            Schema<?> password = loginRequest.getProperties().get("password");
            if (password != null) {
                password.setMinLength(1);
            }
        };
    }
}
