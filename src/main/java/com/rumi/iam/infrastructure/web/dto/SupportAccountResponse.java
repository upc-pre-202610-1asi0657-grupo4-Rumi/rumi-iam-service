package com.rumi.iam.infrastructure.web.dto;

import com.rumi.iam.domain.repository.PlatformUserDirectory;

import java.time.Instant;
import java.util.UUID;

/** A PLATFORM_SUPPORT account and until when it may be used (T10c). */
public record SupportAccountResponse(UUID id, String fullName, String email, String status, Instant accessExpiresAt,
                                     Instant lastLoginAt, Instant createdAt) {

    public static SupportAccountResponse of(PlatformUserDirectory.SupportAccount account) {
        return new SupportAccountResponse(account.id(), account.fullName(), account.email(), account.status().name(),
                account.accessExpiresAt(), account.lastLoginAt(), account.createdAt());
    }
}
