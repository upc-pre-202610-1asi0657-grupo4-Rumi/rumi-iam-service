package com.rumi.iam.application;

import java.time.Duration;
import java.util.Objects;

/**
 * How long a password reset link works (US03 says 30 minutes) and how many reset emails a user can get per hour
 * (3), so that /forgot-password cannot flood a mailbox or run up the cost of the mail provider. Built from
 * configuration by the infrastructure.
 */
public record PasswordResetPolicy(Duration tokenLifetime, int maxRequestsPerHour) {

    public static final Duration RATE_WINDOW = Duration.ofHours(1);

    public PasswordResetPolicy {
        Objects.requireNonNull(tokenLifetime, "Token lifetime is required");
        if (maxRequestsPerHour < 1) {
            throw new IllegalArgumentException("maxRequestsPerHour must be at least 1");
        }
    }
}
