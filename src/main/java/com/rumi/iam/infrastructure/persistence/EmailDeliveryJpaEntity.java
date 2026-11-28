package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.domain.model.EmailDelivery;
import com.rumi.iam.domain.model.EmailDeliveryStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;

/**
 * One row per email, without address or body. New rows are persisted (never merged), so a repeated idempotency
 * key fails on the primary key.
 */
@Entity
@Table(name = "email_deliveries")
public class EmailDeliveryJpaEntity implements Persistable<String> {

    @Id
    @Column(name = "idempotency_key", length = 100)
    private String idempotencyKey;

    @Column(name = "template", nullable = false, length = 50)
    private String template;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private EmailDeliveryStatus status;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "provider_message_id", length = 200)
    private String providerMessageId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "last_error", length = EmailDelivery.ERROR_LENGTH)
    private String lastError;

    @Transient
    private boolean isNew;

    protected EmailDeliveryJpaEntity() {
    }

    static EmailDeliveryJpaEntity fromDomain(EmailDelivery delivery, boolean isNew) {
        EmailDeliveryJpaEntity entity = new EmailDeliveryJpaEntity();
        entity.idempotencyKey = delivery.idempotencyKey();
        entity.template = delivery.template();
        entity.status = delivery.status();
        entity.attempts = delivery.attempts();
        entity.providerMessageId = delivery.providerMessageId();
        entity.createdAt = delivery.createdAt();
        entity.sentAt = delivery.sentAt();
        entity.lastError = delivery.lastError();
        entity.isNew = isNew;
        return entity;
    }

    EmailDelivery toDomain() {
        return new EmailDelivery(idempotencyKey, template, status, attempts, providerMessageId, createdAt, sentAt,
                lastError);
    }

    @Override
    public String getId() {
        return idempotencyKey;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }
}
