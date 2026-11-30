package com.rumi.iam.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * The state of the account of a {@link User}: whether it may sign in, the version of its tokens (raising it makes
 * every token already issued stop working at the gateway), when it last signed in, until when a support account may
 * be used, and the slot (1 or 2) of a PLATFORM_ADMIN: the database allows two slots, so there are never more than two
 * platform administrators.
 *
 * @param status            whether the user may sign in
 * @param tokenVersion      the {@code tv} claim every valid token of the user carries
 * @param lastLoginAt       last password sign-in; null if never
 * @param accessExpiresAt   end of the access of a PLATFORM_SUPPORT account; null for every other role
 * @param platformAdminSlot 1 or 2 for a PLATFORM_ADMIN; null for every other role
 */
public record AccountState(UserStatus status, int tokenVersion, Instant lastLoginAt, Instant accessExpiresAt,
                           Integer platformAdminSlot) {

    public AccountState {
        Objects.requireNonNull(status, "Account status is required");
        if (tokenVersion < 0) {
            throw new IllegalArgumentException("Token version cannot be negative");
        }
        if (platformAdminSlot != null && platformAdminSlot != 1 && platformAdminSlot != 2) {
            throw new IllegalArgumentException("A platform administrator takes slot 1 or 2");
        }
    }

    /** An active account that never signed in. */
    public static AccountState active() {
        return new AccountState(UserStatus.ACTIVE, 0, null, null, null);
    }

    AccountState withStatus(UserStatus newStatus) {
        return new AccountState(newStatus, tokenVersion, lastLoginAt, accessExpiresAt, platformAdminSlot);
    }

    AccountState withNewTokenVersion() {
        return new AccountState(status, tokenVersion + 1, lastLoginAt, accessExpiresAt, platformAdminSlot);
    }

    AccountState withLastLogin(Instant at) {
        return new AccountState(status, tokenVersion, at, accessExpiresAt, platformAdminSlot);
    }
}
