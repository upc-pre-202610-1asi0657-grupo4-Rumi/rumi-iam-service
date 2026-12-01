package com.rumi.iam.infrastructure.notification;

import com.rumi.iam.application.EmailDeliveryService;
import com.rumi.iam.domain.service.EmailAttachment;
import com.rumi.iam.domain.service.EmailMessage;
import com.rumi.iam.domain.service.EmailRecipient;
import com.rumi.iam.domain.service.PlatformEmail;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

class EmailPlatformMessageNotifierTest {

    private static final UUID MESSAGE_ID = UUID.fromString("5b0e7c2a-1d3f-4a6b-8c9d-0e1f2a3b4c5d");
    private static final UUID USER_ID = UUID.fromString("7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f");
    private static final EmailAttachment PDF = new EmailAttachment("Plan de simulacro.pdf", "application/pdf",
            "%PDF-1.7".getBytes(StandardCharsets.US_ASCII));
    private static final EmailRecipient ANA = new EmailRecipient(USER_ID, "ana.torres@rumi.pe", "Ana Torres");

    private final EmailDeliveryService deliveryService = mock(EmailDeliveryService.class);
    private final EmailPlatformMessageNotifier notifier = new EmailPlatformMessageNotifier(deliveryService);

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void rendersTheTextOfTheStaffEscapedWithTheGreetingAndThePdf() {
        PlatformEmail email = new PlatformEmail(MESSAGE_ID, "Simulacro del 5 de diciembre",
                "El viernes hay simulacro.\n<b>Lleven</b> su kit.", PDF);

        EmailMessage message = notifier.message(ANA, email);

        assertThat(message.to()).isEqualTo("ana.torres@rumi.pe");
        assertThat(message.subject()).isEqualTo("Simulacro del 5 de diciembre");
        assertThat(message.idempotencyKey()).isEqualTo("platform-email:" + MESSAGE_ID + ":" + USER_ID);
        assertThat(message.textBody()).startsWith("Hola, Ana Torres:")
                .contains("El viernes hay simulacro.\n<b>Lleven</b> su kit.")
                .contains("Adjuntamos el documento Plan de simulacro.pdf.");
        assertThat(message.htmlBody()).contains("&lt;b&gt;Lleven&lt;/b&gt;").doesNotContain("<b>Lleven</b>")
                .contains("white-space:pre-line").contains("<html lang=\"es\">");
        assertThat(message.attachments()).containsExactly(PDF);
    }

    @Test
    void withoutAttachmentOrNameTheEmailStillReadsWell() {
        PlatformEmail email = new PlatformEmail(MESSAGE_ID, "Aviso", "Texto", null);

        EmailMessage message = notifier.message(new EmailRecipient(USER_ID, "x@rumi.pe", null), email);

        assertThat(message.textBody()).startsWith("Hola:").doesNotContain("Adjuntamos");
        assertThat(message.attachments()).isEmpty();
    }

    @Test
    void sendsOneEmailPerRecipientOnlyAfterTheCommit() {
        EmailRecipient luis = new EmailRecipient(UUID.randomUUID(), "luis@rumi.pe", "Luis");
        TransactionSynchronizationManager.initSynchronization();

        notifier.send(List.of(ANA, luis), new PlatformEmail(MESSAGE_ID, "Aviso", "Texto", null));

        verify(deliveryService, never()).deliver(any(), any());
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        ArgumentCaptor<EmailMessage> sent = ArgumentCaptor.forClass(EmailMessage.class);
        verify(deliveryService, timeout(2_000).times(2)).deliver(eq("platform-message"), sent.capture());
        assertThat(sent.getAllValues()).extracting(EmailMessage::to)
                .containsExactlyInAnyOrder("ana.torres@rumi.pe", "luis@rumi.pe");
    }
}
