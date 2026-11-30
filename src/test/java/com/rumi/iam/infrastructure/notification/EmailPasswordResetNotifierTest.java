package com.rumi.iam.infrastructure.notification;

import com.rumi.iam.UserFixtures;
import com.rumi.iam.application.EmailDeliveryService;
import com.rumi.iam.domain.model.PasswordResetToken;
import com.rumi.iam.domain.service.EmailMessage;
import com.rumi.iam.infrastructure.security.PasswordResetProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

class EmailPasswordResetNotifierTest {

    static final String RAW_TOKEN = "Qm9ndXMtcmF3LXRva2VuLWZvci10ZXN0cy1vbmx5LTEyMw";
    static final UUID TOKEN_ID = UUID.fromString("0b1c2d3e-4f50-4a61-8b72-9c8d7e6f5a4b");
    static final PasswordResetToken TOKEN = PasswordResetToken.issue(
            TOKEN_ID, UserFixtures.USER_ID, "a".repeat(64), UserFixtures.CREATED_AT, Duration.ofMinutes(30));

    private final EmailDeliveryService deliveryService = mock(EmailDeliveryService.class);
    private final EmailPasswordResetNotifier notifier = new EmailPasswordResetNotifier(deliveryService,
            new PasswordResetProperties("http://localhost:4200/reset-password", null, null));

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void theTokenGoesInTheFragmentOfTheLink() {
        assertThat(EmailPasswordResetNotifier.link("https://app.rumi.pe/reset", RAW_TOKEN))
                .isEqualTo("https://app.rumi.pe/reset#token=" + RAW_TOKEN);
        assertThat(EmailPasswordResetNotifier.link("https://app.rumi.pe/reset?lang=es", RAW_TOKEN))
                .isEqualTo("https://app.rumi.pe/reset?lang=es#token=" + RAW_TOKEN);
        assertThat(EmailPasswordResetNotifier.link("https://app.rumi.pe/reset#old", RAW_TOKEN))
                .isEqualTo("https://app.rumi.pe/reset#token=" + RAW_TOKEN);
    }

    @Test
    void buildsTheSpanishEmailWithTheLinkAndTheLimaTime() {
        EmailMessage message = notifier.message(UserFixtures.administrator(), TOKEN, RAW_TOKEN);

        assertThat(message.to()).isEqualTo(UserFixtures.EMAIL);
        assertThat(message.subject()).isEqualTo("Restablece tu contraseña de Rumi");
        assertThat(message.idempotencyKey()).isEqualTo("password-reset:" + TOKEN_ID);
        // created at 15:00 UTC, expires at 15:30 UTC = 10:30 in Lima
        assertThat(message.textBody())
                .contains("Hola, Ana Torres:")
                .contains("http://localhost:4200/reset-password#token=" + RAW_TOKEN)
                .contains("vence en 30 minutos (a las 10:30 del 29/10/2026, hora de Lima)")
                .doesNotContain(UserFixtures.EMAIL);
        assertThat(message.htmlBody()).contains("#token=" + RAW_TOKEN).doesNotContain(UserFixtures.EMAIL);
    }

    @Test
    void theActivationEmailHasItsOwnTextSubjectAndKey() {
        PasswordResetToken activation = PasswordResetToken.issue(TOKEN_ID, UserFixtures.USER_ID, "b".repeat(64),
                UserFixtures.CREATED_AT, Duration.ofHours(72));

        EmailMessage message = notifier.activationMessage(UserFixtures.administrator(), activation, RAW_TOKEN);

        assertThat(message.subject()).isEqualTo("Activa tu cuenta de Rumi");
        assertThat(message.idempotencyKey()).isEqualTo("account-activation:" + TOKEN_ID);
        assertThat(message.textBody())
                .contains("El equipo de Rumi creó una cuenta para ti")
                .contains("http://localhost:4200/reset-password#token=" + RAW_TOKEN)
                .contains("vence en 72 horas (a las 10:00 del 01/11/2026, hora de Lima)");
        assertThat(message.htmlBody()).contains("Activar mi cuenta").contains("#token=" + RAW_TOKEN);
    }

    @Test
    void sendsOnlyAfterTheTransactionCommits() {
        TransactionSynchronizationManager.initSynchronization();

        notifier.notify(UserFixtures.administrator(), TOKEN, RAW_TOKEN);

        verify(deliveryService, after(300).never()).deliver(any(), any());
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        ArgumentCaptor<EmailMessage> sent = ArgumentCaptor.forClass(EmailMessage.class);
        verify(deliveryService, timeout(2000)).deliver(eq("password-reset"), sent.capture());
        assertThat(sent.getValue().idempotencyKey()).isEqualTo("password-reset:" + TOKEN_ID);
    }

    @Test
    void sendsNothingWhenTheTransactionRollsBack() {
        TransactionSynchronizationManager.initSynchronization();

        notifier.notify(UserFixtures.administrator(), TOKEN, RAW_TOKEN);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(deliveryService, after(300).never()).deliver(any(), any());
    }

    @Test
    void withoutATransactionItSendsAtOnceOnAnotherThread() {
        notifier.notify(UserFixtures.administrator(), TOKEN, RAW_TOKEN);

        verify(deliveryService, timeout(2000)).deliver(eq("password-reset"), any());
        verify(deliveryService, never()).deliver(eq("other"), any());
    }
}
