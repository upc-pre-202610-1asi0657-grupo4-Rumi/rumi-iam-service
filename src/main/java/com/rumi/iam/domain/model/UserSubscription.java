package com.rumi.iam.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Local copy of a subscription of Billing (T10b), fed by SubscriptionChanged, so the platform list of users can show
 * and sort by whether a user is subscribed without calling Billing. An administrator may own several (one per
 * building). Billing does not store an active subscription as expired when it ends, so "active" is computed with
 * {@link #isActiveAt(Instant)}.
 *
 * @param updatedAt when the event that wrote it occurred; an older event never overwrites a newer one
 */
public record UserSubscription(UUID subscriptionId, UUID userId, UUID buildingId, String planCode, String status,
                               Instant startsAt, Instant expiresAt, Instant updatedAt) {

    public UserSubscription {
        Objects.requireNonNull(subscriptionId, "subscriptionId is required");
        Objects.requireNonNull(userId, "userId is required");
        Objects.requireNonNull(buildingId, "buildingId is required");
        Objects.requireNonNull(planCode, "planCode is required");
        Objects.requireNonNull(status, "status is required");
        Objects.requireNonNull(updatedAt, "updatedAt is required");
    }

    public boolean isActiveAt(Instant now) {
        return "ACTIVE".equals(status) && expiresAt != null && now.isBefore(expiresAt);
    }
}
