package com.rumi.iam.infrastructure.notification;

import com.rumi.iam.application.EmailDeliveryService;
import com.rumi.iam.domain.model.PasswordResetToken;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.service.EmailMessage;
import com.rumi.iam.domain.service.PasswordResetNotifier;
import com.rumi.iam.infrastructure.email.EmailTemplates;
import com.rumi.iam.infrastructure.security.PasswordResetProperties;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Emails the reset link (US03) as {@code <PASSWORD_RESET_BASE_URL>#token=<token>}: in the fragment, browsers do
 * not send the token to any server, access log or Referer.
 * <p>
 * The email leaves only after the transaction that stored the token commits (if it rolls back, nothing is sent)
 * and on another thread, so the answer of /forgot-password takes the same time whether the email exists or not.
 * The raw token lives only in memory until then: if the process stops before the email is sent, the email is
 * lost and the user asks again. The idempotency key {@code password-reset:<token id>} keeps it from being sent
 * twice.
 */
@Component
public class EmailPasswordResetNotifier implements PasswordResetNotifier {

    static final String TEMPLATE = "password-reset";
    static final String SUBJECT = "Restablece tu contraseña de Rumi";
    static final String ACTIVATION_TEMPLATE = "account-activation";
    static final String ACTIVATION_SUBJECT = "Activa tu cuenta de Rumi";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm 'del' dd/MM/yyyy");
    private static final Logger log = LoggerFactory.getLogger(EmailPasswordResetNotifier.class);

    private final EmailDeliveryService deliveryService;
    private final PasswordResetProperties properties;
    private final EmailTemplates templates = new EmailTemplates();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public EmailPasswordResetNotifier(EmailDeliveryService deliveryService, PasswordResetProperties properties) {
        this.deliveryService = deliveryService;
        this.properties = properties;
    }

    @Override
    public void notify(User user, PasswordResetToken token, String rawToken) {
        sendAfterCommit(TEMPLATE, message(user, token, rawToken));
    }

    /** The activation link of an account created by the staff of Rumi (T10c); same delivery rules. */
    @Override
    public void notifyActivation(User user, PasswordResetToken token, String rawToken) {
        sendAfterCommit(ACTIVATION_TEMPLATE, activationMessage(user, token, rawToken));
    }

    private void sendAfterCommit(String template, EmailMessage message) {
        Runnable send = () -> executor.execute(() -> deliver(template, message));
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

    EmailMessage message(User user, PasswordResetToken token, String rawToken) {
        long ttlMinutes = Duration.between(token.getCreatedAt(), token.getExpiresAt()).toMinutes();
        EmailTemplates.Rendered rendered = templates.render(TEMPLATE, Map.of(
                "fullName", user.getFullName(),
                "link", link(properties.baseUrl(), rawToken),
                "ttlMinutes", String.valueOf(ttlMinutes),
                "expiresAt", TIME.format(token.getExpiresAt().atZone(LIMA))));
        return new EmailMessage(user.getEmail().value(), SUBJECT, rendered.html(), rendered.text(),
                "password-reset:" + token.getId());
    }

    EmailMessage activationMessage(User user, PasswordResetToken token, String rawToken) {
        long ttlHours = Duration.between(token.getCreatedAt(), token.getExpiresAt()).toHours();
        EmailTemplates.Rendered rendered = templates.render(ACTIVATION_TEMPLATE, Map.of(
                "fullName", user.getFullName(),
                "link", link(properties.baseUrl(), rawToken),
                "ttlHours", String.valueOf(ttlHours),
                "expiresAt", TIME.format(token.getExpiresAt().atZone(LIMA))));
        return new EmailMessage(user.getEmail().value(), ACTIVATION_SUBJECT, rendered.html(), rendered.text(),
                "account-activation:" + token.getId());
    }

    static String link(String baseUrl, String rawToken) {
        int fragment = baseUrl.indexOf('#');
        String page = fragment < 0 ? baseUrl : baseUrl.substring(0, fragment);
        return page + "#token=" + rawToken;
    }

    private void deliver(String template, EmailMessage message) {
        try {
            deliveryService.deliver(template, message);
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
