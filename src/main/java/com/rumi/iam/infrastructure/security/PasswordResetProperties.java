package com.rumi.iam.infrastructure.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Page of the frontend that opens the reset links ({@code PASSWORD_RESET_BASE_URL}, the token goes after
 * {@code #token=}), how long a link works ({@code PASSWORD_RESET_TTL}, 30 minutes by default as US03 requires)
 * and how many links a user can get per hour ({@code PASSWORD_RESET_MAX_PER_HOUR}, 3).
 */
@ConfigurationProperties(prefix = "rumi.password-reset")
public record PasswordResetProperties(String baseUrl, Duration ttl, Integer maxRequestsPerHour) {

    static final Duration DEFAULT_TTL = Duration.ofMinutes(30);
    static final int DEFAULT_MAX_REQUESTS_PER_HOUR = 3;

    public PasswordResetProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("rumi.password-reset.base-url is not set");
        }
        if (ttl == null) {
            ttl = DEFAULT_TTL;
        }
        if (ttl.isNegative() || ttl.isZero()) {
            throw new IllegalStateException("rumi.password-reset.ttl must be a positive duration");
        }
        if (maxRequestsPerHour == null) {
            maxRequestsPerHour = DEFAULT_MAX_REQUESTS_PER_HOUR;
        }
        if (maxRequestsPerHour < 1) {
            throw new IllegalStateException("rumi.password-reset.max-requests-per-hour must be at least 1");
        }
    }
}
