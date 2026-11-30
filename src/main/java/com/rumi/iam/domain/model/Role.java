package com.rumi.iam.domain.model;

/**
 * Roles carried in the {@code role} claim of the tokens, as rumi-api-gateway expects them. ADMINISTRATOR and RESIDENT
 * are users of a building; PLATFORM_ADMIN ("Admin Rumi", at most two accounts) and PLATFORM_SUPPORT ("Soporte Rumi",
 * accounts that expire) are the staff of Rumi: they reach only /api/v1/platform/** and never the data of a building.
 */
public enum Role {
    ADMINISTRATOR,
    RESIDENT,
    PLATFORM_ADMIN,
    PLATFORM_SUPPORT;

    public boolean isPlatform() {
        return this == PLATFORM_ADMIN || this == PLATFORM_SUPPORT;
    }
}
