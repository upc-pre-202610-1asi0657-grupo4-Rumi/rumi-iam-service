package com.rumi.iam.domain.service;

/**
 * Port to the provider that delivers emails. rumi.email.provider selects the adapter: fake (default, keeps the
 * messages in memory), smtp (Mailpit in local) or ses (Amazon SES). An adapter makes one attempt; retries and
 * idempotency belong to the caller (EmailDeliveryService).
 */
public interface EmailSender {

    /**
     * Sends the message once.
     *
     * @return the id the provider gave to the message
     * @throws EmailSendException when the provider did not take the message, saying whether retrying can help
     */
    String send(EmailMessage message);
}
