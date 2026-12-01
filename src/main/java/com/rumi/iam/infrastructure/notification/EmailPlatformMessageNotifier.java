package com.rumi.iam.infrastructure.notification;

import com.rumi.iam.application.EmailDeliveryService;
import com.rumi.iam.domain.service.EmailMessage;
import com.rumi.iam.domain.service.EmailRecipient;
import com.rumi.iam.domain.service.PlatformEmail;
import com.rumi.iam.domain.service.PlatformEmailNotifier;
import com.rumi.iam.infrastructure.email.EmailTemplates;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Sends the emails of the platform (T10e) with the template platform-message: the subject and the body of the staff,
 * escaped in the HTML version, and the PDF as an attachment. One email per recipient with the idempotency key
 * {@code platform-email:<messageId>:<userId>}, so a retry never delivers it twice.
 * <p>
 * Like the reset links, the emails leave after the transaction that audited the send commits (nothing leaves if it
 * rolls back) and on another thread, so the answer does not wait for the provider.
 */
@Component
public class EmailPlatformMessageNotifier implements PlatformEmailNotifier {

    static final String TEMPLATE = "platform-message";
    private static final Logger log = LoggerFactory.getLogger(EmailPlatformMessageNotifier.class);

    private final EmailDeliveryService deliveryService;
    private final EmailTemplates templates = new EmailTemplates();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public EmailPlatformMessageNotifier(EmailDeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @Override
    public void send(List<EmailRecipient> recipients, PlatformEmail email) {
        List<EmailMessage> messages = recipients.stream().map(recipient -> message(recipient, email)).toList();
        Runnable send = () -> executor.execute(() -> messages.forEach(this::deliver));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    EmailMessage message(EmailRecipient recipient, PlatformEmail email) {
        EmailTemplates.Rendered rendered = templates.render(TEMPLATE, Map.of(
                "subject", email.subject(),
                "greeting", recipient.fullName().isEmpty() ? "Hola:" : "Hola, " + recipient.fullName() + ":",
                "body", email.body(),
                "attachmentNote", email.attachment() == null ? ""
                        : "Adjuntamos el documento " + email.attachment().filename() + "."));
        return new EmailMessage(recipient.email(), email.subject(), rendered.html(), rendered.text(),
                "platform-email:" + email.messageId() + ":" + recipient.userId(),
                email.attachment() == null ? List.of() : List.of(email.attachment()));
    }

    private void deliver(EmailMessage message) {
        try {
            deliveryService.deliver(TEMPLATE, message);
        } catch (RuntimeException failure) {
            log.error("Email {} could not be handled: {}", message.idempotencyKey(),
                    failure.getClass().getSimpleName());
        }
    }

    @PreDestroy
    void shutdown() throws InterruptedException {
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);
    }
}
