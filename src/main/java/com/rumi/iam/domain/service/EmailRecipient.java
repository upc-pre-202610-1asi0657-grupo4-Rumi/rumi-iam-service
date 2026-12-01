package com.rumi.iam.domain.service;

import java.util.Objects;
import java.util.UUID;

/**
 * Who receives an email of the platform. {@link #toString()} leaves out the address and the name.
 */
public record EmailRecipient(UUID userId, String email, String fullName) {

    public EmailRecipient {
        Objects.requireNonNull(userId, "Recipient id is required");
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Recipient email is required");
        }
        fullName = fullName == null || fullName.isBlank() ? "" : fullName.trim();
    }

    @Override
    public String toString() {
        return "EmailRecipient[userId=" + userId + "]";
    }
}
