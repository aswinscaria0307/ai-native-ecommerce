package com.ainative.ecommerce.auth.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import java.util.List;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The {@code auth.*} settings from {@code application.yml} (tasks.md T003). Validated at
 * startup, so a bad value stops the application instead of weakening authentication.
 *
 * @param session        token lifetime (research.md R2)
 * @param password       BCrypt settings (research.md R4)
 * @param rateLimit      failed-login limits and retention (research.md R7)
 * @param trustedProxies CIDR ranges allowed to set {@code X-Forwarded-For}; empty means none
 *                       (research.md R8)
 */
@Validated
@ConfigurationProperties("auth")
public record AuthProperties(
        @Valid @NotNull Session session,
        @Valid @NotNull Password password,
        @Valid @NotNull RateLimit rateLimit,
        List<String> trustedProxies) {

    public AuthProperties {
        trustedProxies = trustedProxies == null ? List.of() : List.copyOf(trustedProxies);
    }

    /** @param ttl absolute token lifetime ({@code PT8H} by default) */
    public record Session(@NotNull @DurationMin(seconds = 1) Duration ttl) {
    }

    /** @param bcryptStrength BCrypt cost factor (12 by default; BCrypt accepts 4–31) */
    public record Password(@Min(4) @Max(31) int bcryptStrength) {
    }

    public record RateLimit(
            @Positive int maxFailuresPerEmailIp,
            @Positive int maxFailuresPerIp,
            @NotNull @DurationMin(seconds = 1) Duration window,
            @NotNull @DurationMin(seconds = 1) Duration retention,
            @NotNull @DurationMin(seconds = 1) Duration cleanupInterval) {
    }
}
