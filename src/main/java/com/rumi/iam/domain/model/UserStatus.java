package com.rumi.iam.domain.model;

/**
 * Whether a user may sign in. Only an ACTIVE user gets tokens.
 */
public enum UserStatus {
    /** Created by the platform; the user has not set its password yet. */
    PENDING_ACTIVATION,
    ACTIVE,
    /** Suspended by a PLATFORM_ADMIN; reactivating it makes it ACTIVE again. */
    SUSPENDED,
    /** A PLATFORM_SUPPORT account past its access expiry date. */
    EXPIRED,
    /** Anonymized (Ley 29733): its personal data is gone and it never signs in again. */
    DELETED
}
