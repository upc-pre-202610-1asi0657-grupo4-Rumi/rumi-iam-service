package com.rumi.iam.infrastructure.web.dto;

import com.rumi.iam.domain.model.User;

import java.time.Instant;
import java.util.UUID;

/** An account created by a PLATFORM_ADMIN (T10c): pending activation until its owner chooses a password. */
public record CreatedAccountResponse(UUID id, String email, String fullName, String role, String status,
                                     Instant accessExpiresAt) {

    public static CreatedAccountResponse of(User user) {
        return new CreatedAccountResponse(user.getId(), user.getEmail().value(), user.getFullName(),
                user.getRole().name(), user.getAccount().status().name(), user.getAccount().accessExpiresAt());
    }
}
