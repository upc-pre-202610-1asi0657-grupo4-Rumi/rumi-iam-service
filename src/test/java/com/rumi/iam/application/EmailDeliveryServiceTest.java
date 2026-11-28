package com.rumi.iam.application;

import com.rumi.iam.MutableClock;
import com.rumi.iam.domain.model.EmailDelivery;
import com.rumi.iam.domain.model.EmailDeliveryStatus;
import com.rumi.iam.domain.repository.EmailDeliveryRepository;
import com.rumi.iam.domain.service.EmailMessage;
import com.rumi.iam.domain.service.EmailSendException;
import com.rumi.iam.domain.service.EmailSendException.Outcome;
import com.rumi.iam.domain.service.EmailSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class EmailDeliveryServiceTest {

    static final Instant NOW = Instant.parse("2026-11-28T15:00:00Z");
    static final EmailMessage MESSAGE = new EmailMessage("ana.torres@rumi.pe", "Asunto", "<p>Hola</p>", "Hola",
            "password-reset:7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f");

    private final InMemoryEmailDeliveryRepository repository = new InMemoryEmailDeliveryRepository();
    private final ScriptedSender sender = new ScriptedSender();
    private final List<Duration> pauses = new ArrayList<>();
    private final EmailDeliveryService service = new EmailDeliveryService(sender, repository,
            new EmailRetryPolicy(3, Duration.ofSeconds(1)), new MutableClock(NOW), pauses::add);

    @Test
    void sendsAnEmailAndRecordsTheProviderId() {
        assertThat(service.deliver("password-reset", MESSAGE)).isEqualTo(EmailDeliveryStatus.SENT);

        assertThat(sender.attempts).isEqualTo(1);
        assertThat(repository.find()).hasValueSatisfying(delivery -> {
            assertThat(delivery.status()).isEqualTo(EmailDeliveryStatus.SENT);
            assertThat(delivery.attempts()).isEqualTo(1);
            assertThat(delivery.providerMessageId()).isEqualTo("provider-1");
            assertThat(delivery.sentAt()).isEqualTo(NOW);
            assertThat(delivery.template()).isEqualTo("password-reset");
        });
    }

    @Test
    void retriesATransientFailureWithBackoff() {
        sender.failures.add(Outcome.TRANSIENT);

        assertThat(service.deliver("password-reset", MESSAGE)).isEqualTo(EmailDeliveryStatus.SENT);

        assertThat(sender.attempts).isEqualTo(2);
        assertThat(pauses).containsExactly(Duration.ofSeconds(1));
        assertThat(repository.find().orElseThrow().attempts()).isEqualTo(2);
    }

    @Test
    void givesUpAfterTheLastAttempt() {
        sender.failures.addAll(List.of(Outcome.TRANSIENT, Outcome.TRANSIENT, Outcome.TRANSIENT));

        assertThat(service.deliver("password-reset", MESSAGE)).isEqualTo(EmailDeliveryStatus.FAILED);

        assertThat(sender.attempts).isEqualTo(3);
        assertThat(pauses).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2));
        assertThat(repository.find().orElseThrow().lastError()).isEqualTo("TRANSIENT failure");
    }

    @Test
    void doesNotRetryAPermanentFailure() {
        sender.failures.add(Outcome.PERMANENT);

        assertThat(service.deliver("password-reset", MESSAGE)).isEqualTo(EmailDeliveryStatus.FAILED);

        assertThat(sender.attempts).isEqualTo(1);
        assertThat(pauses).isEmpty();
    }

    @Test
    void doesNotRetryWhenTheProviderMayHaveTakenTheEmail() {
        sender.failures.add(Outcome.UNKNOWN);

        assertThat(service.deliver("password-reset", MESSAGE)).isEqualTo(EmailDeliveryStatus.UNKNOWN);

        assertThat(sender.attempts).isEqualTo(1);
        assertThat(repository.find().orElseThrow().status()).isEqualTo(EmailDeliveryStatus.UNKNOWN);
    }

    @Test
    void anUnexpectedFailureCountsAsUnknown() {
        EmailDeliveryService crashing = new EmailDeliveryService(message -> {
            throw new IllegalStateException("bug");
        }, repository, new EmailRetryPolicy(3, Duration.ofSeconds(1)), new MutableClock(NOW), pauses::add);

        assertThat(crashing.deliver("password-reset", MESSAGE)).isEqualTo(EmailDeliveryStatus.UNKNOWN);
        assertThat(pauses).isEmpty();
    }

    @Test
    void neverSendsTheSameEmailTwice() {
        service.deliver("password-reset", MESSAGE);

        assertThat(service.deliver("password-reset", MESSAGE)).isEqualTo(EmailDeliveryStatus.SENT);

        assertThat(sender.attempts).isEqualTo(1);
    }

    @Test
    void aFailedEmailIsNotSentAgainWithTheSameKey() {
        sender.failures.add(Outcome.PERMANENT);
        service.deliver("password-reset", MESSAGE);

        assertThat(service.deliver("password-reset", MESSAGE)).isEqualTo(EmailDeliveryStatus.FAILED);

        assertThat(sender.attempts).isEqualTo(1);
    }

    @Test
    void theLogsNeverHoldTheAddressOrTheBody(CapturedOutput output) {
        sender.failures.add(Outcome.TRANSIENT);

        service.deliver("password-reset", MESSAGE);

        assertThat(output.getOut())
                .contains("a***@rumi.pe")
                .doesNotContain("ana.torres@rumi.pe")
                .doesNotContain("<p>Hola</p>");
    }

    /** Fails with the queued outcomes, then succeeds. */
    static class ScriptedSender implements EmailSender {

        final Deque<Outcome> failures = new ArrayDeque<>();
        int attempts;

        @Override
        public String send(EmailMessage message) {
            attempts++;
            Outcome failure = failures.poll();
            if (failure != null) {
                throw new EmailSendException(failure, failure + " failure", null);
            }
            return "provider-" + attempts;
        }
    }

    static class InMemoryEmailDeliveryRepository implements EmailDeliveryRepository {

        private final Map<String, EmailDelivery> deliveries = new HashMap<>();

        @Override
        public boolean createIfAbsent(EmailDelivery delivery) {
            return deliveries.putIfAbsent(delivery.idempotencyKey(), delivery) == null;
        }

        @Override
        public EmailDelivery update(EmailDelivery delivery) {
            deliveries.put(delivery.idempotencyKey(), delivery);
            return delivery;
        }

        @Override
        public Optional<EmailDelivery> findByIdempotencyKey(String idempotencyKey) {
            return Optional.ofNullable(deliveries.get(idempotencyKey));
        }

        Optional<EmailDelivery> find() {
            return findByIdempotencyKey(MESSAGE.idempotencyKey());
        }
    }
}
