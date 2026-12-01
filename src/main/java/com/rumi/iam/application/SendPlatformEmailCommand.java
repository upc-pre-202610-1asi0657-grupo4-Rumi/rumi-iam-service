package com.rumi.iam.application;

import com.rumi.iam.domain.model.Role;

import java.util.UUID;

/**
 * An email of the platform (T10e). Exactly one of {@code userId} (one user) or {@code role} (every active user with
 * that role: ADMINISTRATOR or RESIDENT) names the recipients.
 *
 * @param attachment the uploaded file, or null
 */
public record SendPlatformEmailCommand(UUID userId, Role role, String subject, String body, String reason,
                                       Upload attachment) {

    /**
     * A file as the client sent it: nothing is trusted yet (name, type or content).
     */
    public record Upload(String filename, String contentType, byte[] content) {

        @Override
        public String toString() {
            return "Upload[contentType=" + contentType + ", size=" + (content == null ? 0 : content.length) + "]";
        }
    }
}
