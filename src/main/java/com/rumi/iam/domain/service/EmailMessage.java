package com.rumi.iam.domain.service;

import java.util.List;
import java.util.Objects;

/**
 * An email to send through {@link EmailSender}. {@code idempotencyKey} identifies the email (for example
 * {@code password-reset:<token id>}): the same key is never delivered twice. {@link #toString()} masks the
 * recipient and leaves out the bodies and the attachments, so a message can never put an address, a link or a file
 * in a log. Most emails have no attachments; the messages of the platform (T10e) may carry one PDF.
 */
public record EmailMessage(String to, String subject, String htmlBody, String textBody, String idempotencyKey,
                           List<EmailAttachment> attachments) {

    public EmailMessage {
        requireText(to, "Recipient");
        requireText(subject, "Subject");
        requireText(htmlBody, "HTML body");
        requireText(textBody, "Text body");
        requireText(idempotencyKey, "Idempotency key");
        if (subject.contains("\r") || subject.contains("\n")) {
            throw new IllegalArgumentException("Subject must be a single line");
        }
        attachments = attachments == null ? List.of() : List.copyOf(attachments);
    }

    /** An email without attachments. */
    public EmailMessage(String to, String subject, String htmlBody, String textBody, String idempotencyKey) {
        this(to, subject, htmlBody, textBody, idempotencyKey, List.of());
    }

    /** The recipient as it may appear in a log: {@code a***@rumi.pe}. */
    public String maskedRecipient() {
        return mask(to);
    }

    public static String mask(String address) {
        int at = address == null ? -1 : address.indexOf('@');
        if (at < 1) {
            return "***";
        }
        return address.charAt(0) + "***" + address.substring(at);
    }

    @Override
    public String toString() {
        return "EmailMessage[to=" + maskedRecipient() + ", idempotencyKey=" + idempotencyKey
                + (attachments.isEmpty() ? "" : ", attachments=" + attachments.size()) + "]";
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name + " is required");
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
