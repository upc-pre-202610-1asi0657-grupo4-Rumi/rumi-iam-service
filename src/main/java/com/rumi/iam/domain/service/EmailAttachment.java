package com.rumi.iam.domain.service;

import java.util.Arrays;
import java.util.Objects;

/**
 * A file attached to an email. The content is copied on the way in and on the way out, so nobody can change it
 * after it was checked, and {@link #toString()} leaves it out, so a file never reaches a log.
 *
 * @param filename    name shown to the recipient
 * @param contentType MIME type of the file, for example application/pdf
 * @param content     bytes of the file
 */
public record EmailAttachment(String filename, String contentType, byte[] content) {

    public EmailAttachment {
        if (filename == null || filename.isBlank()) {
            throw new IllegalArgumentException("Attachment filename is required");
        }
        if (contentType == null || contentType.isBlank()) {
            throw new IllegalArgumentException("Attachment content type is required");
        }
        Objects.requireNonNull(content, "Attachment content is required");
        content = content.clone();
    }

    @Override
    public byte[] content() {
        return content.clone();
    }

    public int size() {
        return content.length;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof EmailAttachment that
                && filename.equals(that.filename)
                && contentType.equals(that.contentType)
                && Arrays.equals(content, that.content);
    }

    @Override
    public int hashCode() {
        return Objects.hash(filename, contentType, Arrays.hashCode(content));
    }

    @Override
    public String toString() {
        return "EmailAttachment[contentType=" + contentType + ", size=" + content.length + "]";
    }
}
