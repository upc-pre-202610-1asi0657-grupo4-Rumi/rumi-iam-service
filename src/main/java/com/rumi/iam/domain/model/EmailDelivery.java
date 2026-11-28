package com.rumi.iam.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * The delivery of one email, identified by its idempotency key. It holds no address and no body: only what is
 * needed to never send the same email twice and to see what happened.
 */
public record EmailDelivery(
        String idempotencyKey,
        String template,
        EmailDeliveryStatus status,
        int attempts,
        String providerMessageId,
        Instant createdAt,
        Instant sentAt,
        String lastError
) {

    public static final int ERROR_LENGTH = 200;

    public EmailDelivery {
        Objects.requireNonNull(idempotencyKey, "Idempotency key is required");
        Objects.requireNonNull(template, "Template is required");
        Objects.requireNonNull(status, "Status is required");
        Objects.requireNonNull(createdAt, "Creation time is required");
        if (lastError != null && lastError.length() > ERROR_LENGTH) {
            lastError = lastError.substring(0, ERROR_LENGTH);
        }
    }

    public static EmailDelivery pending(String idempotencyKey, String template, Instant now) {
        return new EmailDelivery(idempotencyKey, template, EmailDeliveryStatus.PENDING, 0, null, now, null, null);
    }

    public EmailDelivery sent(int attempts, String providerMessageId, Instant now) {
        return new EmailDelivery(idempotencyKey, template, EmailDeliveryStatus.SENT, attempts, providerMessageId,
                createdAt, now, null);
    }

    public EmailDelivery failed(int attempts, String error) {
        return new EmailDelivery(idempotencyKey, template, EmailDeliveryStatus.FAILED, attempts, null, createdAt,
                null, error);
    }

    public EmailDelivery unknown(int attempts, String error) {
        return new EmailDelivery(idempotencyKey, template, EmailDeliveryStatus.UNKNOWN, attempts, null, createdAt,
                null, error);
    }
}
