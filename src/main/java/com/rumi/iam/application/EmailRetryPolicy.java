package com.rumi.iam.application;

import java.time.Duration;
import java.util.Objects;

/**
 * How many times an email is tried (the first attempt included) and the wait before the second one; each next
 * wait doubles (1 s, 2 s with the defaults). Only transient failures are retried.
 */
public record EmailRetryPolicy(int maxAttempts, Duration initialBackoff) {

    public EmailRetryPolicy {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1");
        }
        Objects.requireNonNull(initialBackoff, "initialBackoff is required");
        if (initialBackoff.isNegative()) {
            throw new IllegalArgumentException("initialBackoff must not be negative");
        }
    }

    /** The wait after the failed attempt number {@code attempt} (1-based). */
    public Duration backoffAfter(int attempt) {
        return initialBackoff.multipliedBy(1L << Math.min(attempt - 1, 20));
    }
}
