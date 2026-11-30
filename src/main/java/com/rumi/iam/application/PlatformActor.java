package com.rumi.iam.application;

import com.rumi.iam.domain.model.Role;

import java.util.Objects;
import java.util.UUID;

/**
 * A member of the staff of Rumi acting on /api/v1/platform/**, from the headers of the gateway.
 *
 * @param userId the PLATFORM_ADMIN or PLATFORM_SUPPORT
 * @param role   its role
 */
public record PlatformActor(UUID userId, Role role) {

    public PlatformActor {
        Objects.requireNonNull(userId, "Actor id is required");
        if (role == null || !role.isPlatform()) {
            throw new PlatformAccessDeniedException("Only the staff of Rumi reaches the platform");
        }
    }

    /** Critical operations are for a PLATFORM_ADMIN only (403 for PLATFORM_SUPPORT). */
    public void requireAdmin() {
        if (role != Role.PLATFORM_ADMIN) {
            throw new PlatformAccessDeniedException("Only an Admin Rumi can do this");
        }
    }
}
