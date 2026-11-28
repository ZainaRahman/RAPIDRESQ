package com.rapidresq.common.config;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Strongly-typed application configuration bound from the {@code app.*} namespace.
 * Secrets (JWT secret, database password) are injected through environment variables.
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @Valid @NotNull Jwt jwt,
        @Valid @NotNull Cors cors,
        @Valid @NotNull RateLimit rateLimit,
        @Valid @NotNull Seed seed) {

    public record Jwt(String secret, @NotNull Duration expiration, String issuer) {
    }

    public record Cors(List<String> allowedOrigins) {
    }

    public record RateLimit(@Min(1) int maxAttempts, @NotNull Duration window) {
    }

    /**
     * Development-only demo data seeding. Never enable in production.
     */
    public record Seed(boolean enabled, boolean reset) {
    }
}
