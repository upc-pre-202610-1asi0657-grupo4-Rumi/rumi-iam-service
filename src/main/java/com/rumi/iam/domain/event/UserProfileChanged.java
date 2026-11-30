package com.rumi.iam.domain.event;

import com.rumi.iam.domain.model.User;

import java.time.Instant;
import java.util.UUID;

/**
 * The name, role or account status of a user changed (T10b), or the user was created. Building keeps the name and
 * status for the platform list of buildings (its administrator). Only the name: no email, phone or password
 * (Ley 29733, minimization).
 */
public record UserProfileChanged(UUID eventId, UUID userId, String fullName, String role, String status,
                                 Instant occurredAt) {

    public static final String EVENT_TYPE = "UserProfileChanged";

    public static UserProfileChanged of(User user, Instant occurredAt) {
        return new UserProfileChanged(UUID.randomUUID(), user.getId(), user.getFullName(), user.getRole().name(),
                user.getAccount().status().name(), occurredAt);
    }
}
