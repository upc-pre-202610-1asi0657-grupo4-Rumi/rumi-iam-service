package com.rumi.iam.domain.service;

import java.util.Objects;
import java.util.UUID;

/**
 * An email that a PLATFORM_ADMIN sends to users (T10e): a subject and a plain-text body written by the staff, and at
 * most one PDF. The templates add the greeting and the footer of Rumi; the body is never interpreted as HTML.
 *
 * @param messageId  identifies the send; each recipient gets the key {@code platform-email:<messageId>:<userId>}
 * @param subject    one line
 * @param body       plain text; line breaks are kept
 * @param attachment the PDF, or null
 */
public record PlatformEmail(UUID messageId, String subject, String body, EmailAttachment attachment) {

    public PlatformEmail {
        Objects.requireNonNull(messageId, "Message id is required");
        if (subject == null || subject.isBlank() || body == null || body.isBlank()) {
            throw new IllegalArgumentException("Subject and body are required");
        }
    }

    @Override
    public String toString() {
        return "PlatformEmail[messageId=" + messageId + ", attachment=" + (attachment != null) + "]";
    }
}
