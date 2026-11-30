package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.domain.model.UserSubscription;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_subscriptions")
public class UserSubscriptionJpaEntity {

    @Id
    @Column(name = "subscription_id")
    private UUID subscriptionId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "building_id", nullable = false)
    private UUID buildingId;

    @Column(name = "plan_code", nullable = false, length = 20)
    private String planCode;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "starts_at")
    private Instant startsAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserSubscriptionJpaEntity() {
    }

    UserSubscriptionJpaEntity(UserSubscription subscription) {
        this.subscriptionId = subscription.subscriptionId();
        this.userId = subscription.userId();
        this.buildingId = subscription.buildingId();
        this.planCode = subscription.planCode();
        this.status = subscription.status();
        this.startsAt = subscription.startsAt();
        this.expiresAt = subscription.expiresAt();
        this.updatedAt = subscription.updatedAt();
    }

    UserSubscription toDomain() {
        return new UserSubscription(subscriptionId, userId, buildingId, planCode, status, startsAt, expiresAt,
                updatedAt);
    }
}
