package com.rumi.iam.domain.repository;

import com.rumi.iam.domain.model.EmailDelivery;

import java.util.Optional;

public interface EmailDeliveryRepository {

    /**
     * Stores a new delivery. Returns false, without changing anything, when a delivery with the same idempotency
     * key already exists (the email is being sent or was already handled).
     */
    boolean createIfAbsent(EmailDelivery delivery);

    EmailDelivery update(EmailDelivery delivery);

    Optional<EmailDelivery> findByIdempotencyKey(String idempotencyKey);
}
