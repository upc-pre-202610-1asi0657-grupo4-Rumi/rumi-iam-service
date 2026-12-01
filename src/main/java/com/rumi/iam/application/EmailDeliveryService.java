package com.rumi.iam.application;

import com.rumi.iam.domain.model.EmailDelivery;
import com.rumi.iam.domain.model.EmailDeliveryStatus;
import com.rumi.iam.domain.repository.EmailDeliveryRepository;
import com.rumi.iam.domain.service.EmailMessage;
import com.rumi.iam.domain.service.EmailSendException;
import com.rumi.iam.domain.service.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;

/**
 * Delivers an email at most once per idempotency key:
 * <ol>
 *   <li>the delivery is recorded as PENDING; if the key already exists the email is not sent again;</li>
 *   <li>a transient failure is retried with backoff, up to {@link EmailRetryPolicy#maxAttempts()};</li>
 *   <li>a permanent failure is not retried (FAILED), and an unknown one neither (UNKNOWN: the provider may have
 *       taken the message, and a retry could deliver it twice).</li>
 * </ol>
 * Logs carry the template, the key and the masked recipient, never the address, the body or a link.
 */
public class EmailDeliveryService {

    private static final Logger log = LoggerFactory.getLogger(EmailDeliveryService.class);

    /** Waits between two attempts; tests replace it so they do not sleep. */
    @FunctionalInterface
    public interface Pause {
        void sleep(Duration duration) throws InterruptedException;
    }

    private final EmailSender sender;
    private final EmailDeliveryRepository repository;
    private final EmailRetryPolicy retryPolicy;
    private final Clock clock;
    private final Pause pause;

    public EmailDeliveryService(EmailSender sender, EmailDeliveryRepository repository, EmailRetryPolicy retryPolicy,
                                Clock clock, Pause pause) {
        this.sender = Objects.requireNonNull(sender);
        this.repository = Objects.requireNonNull(repository);
        this.retryPolicy = Objects.requireNonNull(retryPolicy);
        this.clock = Objects.requireNonNull(clock);
        this.pause = Objects.requireNonNull(pause);
    }

    public EmailDeliveryStatus deliver(String template, EmailMessage message) {
        EmailDelivery delivery = EmailDelivery.pending(message.idempotencyKey(), template, Timestamps.now(clock));
        if (!repository.createIfAbsent(delivery)) {
            log.info("Email {} {} was already handled; not sent again", template, message.idempotencyKey());
            return repository.findByIdempotencyKey(message.idempotencyKey())
                    .map(EmailDelivery::status)
                    .orElse(EmailDeliveryStatus.PENDING);
        }
        for (int attempt = 1; ; attempt++) {
            try {
                String providerMessageId = sender.send(message);
                repository.update(delivery.sent(attempt, providerMessageId, Timestamps.now(clock)));
                log.info("Email {} {} sent to {} (attempt {})", template, message.idempotencyKey(),
                        message.maskedRecipient(), attempt);
                return EmailDeliveryStatus.SENT;
            } catch (EmailSendException failure) {
                if (failure.outcome() == EmailSendException.Outcome.TRANSIENT && attempt < retryPolicy.maxAttempts()) {
                    log.warn("Email {} {} failed (attempt {}): {}; retrying", template, message.idempotencyKey(),
                            attempt, failure.getMessage());
                    if (!waitBeforeRetry(attempt)) {
                        return finish(delivery.failed(attempt, "Interrupted before retrying"), template);
                    }
                    continue;
                }
                EmailDelivery finished = failure.outcome() == EmailSendException.Outcome.UNKNOWN
                        ? delivery.unknown(attempt, failure.getMessage())
                        : delivery.failed(attempt, failure.getMessage());
                return finish(finished, template);
            } catch (RuntimeException unexpected) {
                return finish(delivery.unknown(attempt, "Unexpected " + unexpected.getClass().getSimpleName()),
                        template);
            }
        }
    }

    private boolean waitBeforeRetry(int attempt) {
        try {
            pause.sleep(retryPolicy.backoffAfter(attempt));
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private EmailDeliveryStatus finish(EmailDelivery delivery, String template) {
        repository.update(delivery);
        log.warn("Email {} {} not delivered ({} after {} attempt(s)): {}", template, delivery.idempotencyKey(),
                delivery.status(), delivery.attempts(), delivery.lastError());
        return delivery.status();
    }
}
