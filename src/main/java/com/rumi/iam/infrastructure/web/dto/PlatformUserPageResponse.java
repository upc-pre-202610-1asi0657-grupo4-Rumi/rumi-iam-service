package com.rumi.iam.infrastructure.web.dto;

import com.rumi.iam.domain.repository.PlatformUserDirectory;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** A page of the platform list of users (T10c). */
public record PlatformUserPageResponse(List<Item> items, int page, int size, long totalElements, int totalPages,
                                       @Schema(description = "Users of each role matching the filters but the role")
                                       Map<String, Long> totalsByRole) {

    public static PlatformUserPageResponse of(PlatformUserDirectory.UserPage page) {
        Map<String, Long> totals = new TreeMap<>();
        page.totalsByRole().forEach((role, count) -> totals.put(role.name(), count));
        int totalPages = (int) ((page.totalElements() + page.size() - 1) / page.size());
        return new PlatformUserPageResponse(page.items().stream().map(Item::of).toList(), page.page(), page.size(),
                page.totalElements(), totalPages, totals);
    }

    @Schema(name = "PlatformUserItem")
    public record Item(UUID id, String fullName, String email, String role, String status, Instant createdAt,
                       Instant lastLoginAt, Subscription subscription) {

        static Item of(PlatformUserDirectory.UserRow row) {
            return new Item(row.id(), row.fullName(), row.email(), row.role().name(), row.status().name(),
                    row.createdAt(), row.lastLoginAt(), new Subscription(row.subscription().active(),
                    row.subscription().planCode(), row.subscription().expiresAt()));
        }
    }

    @Schema(name = "PlatformUserSubscription", description = "The best subscription of the user (an active one first)")
    public record Subscription(boolean active, String planCode, Instant expiresAt) {
    }
}
