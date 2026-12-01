package com.rumi.iam.infrastructure.web.dto;

import com.rumi.iam.application.PlatformUserService;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.model.UserSubscription;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A user for the staff of Rumi (T10c): no password, no operational data of any building. */
public record PlatformUserDetailResponse(
        UUID id, String fullName, String email, String role, String status, Instant createdAt, Instant lastLoginAt,
        @Schema(description = "Only for PLATFORM_SUPPORT") Instant accessExpiresAt,
        List<UUID> buildingIds,
        @Schema(description = "The alert phone with most digits hidden; null if the user gave none",
                example = "+51******565") String alertPhone,
        List<SubscriptionItem> subscriptions
) {

    public static PlatformUserDetailResponse of(PlatformUserService.UserDetail detail, Instant now) {
        User user = detail.user();
        return new PlatformUserDetailResponse(user.getId(), user.getFullName(), user.getEmail().value(),
                user.getRole().name(), detail.status().name(), user.getCreatedAt(), user.getAccount().lastLoginAt(),
                user.getAccount().accessExpiresAt(), user.getBuildingIds().stream().sorted().toList(),
                detail.maskedPhone().orElse(null),
                detail.subscriptions().stream().map(subscription -> SubscriptionItem.of(subscription, now)).toList());
    }

    @Schema(name = "PlatformUserSubscriptionItem")
    public record SubscriptionItem(UUID subscriptionId, UUID buildingId, String planCode, String status,
                                   Instant startsAt, Instant expiresAt, boolean active) {

        static SubscriptionItem of(UserSubscription subscription, Instant now) {
            return new SubscriptionItem(subscription.subscriptionId(), subscription.buildingId(),
                    subscription.planCode(), subscription.status(), subscription.startsAt(),
                    subscription.expiresAt(), subscription.isActiveAt(now));
        }
    }
}
