package com.rumi.iam.domain.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailMessageTest {

    @Test
    void toStringMasksTheRecipientAndLeavesOutTheBodies() {
        EmailMessage message = new EmailMessage("ana.torres@rumi.pe", "Asunto", "<a href=\"x#token=secreto\">",
                "x#token=secreto", "password-reset:1");

        assertThat(message.toString())
                .isEqualTo("EmailMessage[to=a***@rumi.pe, idempotencyKey=password-reset:1]")
                .doesNotContain("secreto");
    }

    @Test
    void anAttachmentIsCopiedAndNeverPrinted() {
        byte[] pdf = "%PDF-1.7 secreto".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        EmailAttachment attachment = new EmailAttachment("aviso.pdf", "application/pdf", pdf);
        EmailMessage message = new EmailMessage("ana.torres@rumi.pe", "Asunto", "<p>x</p>", "x",
                "platform-email:1:2", java.util.List.of(attachment));
        pdf[0] = 'X';

        assertThat(message.attachments()).containsExactly(
                new EmailAttachment("aviso.pdf", "application/pdf",
                        "%PDF-1.7 secreto".getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        assertThat(message.toString())
                .isEqualTo("EmailMessage[to=a***@rumi.pe, idempotencyKey=platform-email:1:2, attachments=1]");
        assertThat(attachment.toString()).isEqualTo("EmailAttachment[contentType=application/pdf, size=16]")
                .doesNotContain("secreto", "aviso");
    }

    @Test
    void theSubjectIsASingleLine() {
        assertThatThrownBy(() -> new EmailMessage("a@rumi.pe", "Asunto\r\nBcc: x@y.z", "<p>x</p>", "x", "k:1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Subject must be a single line");
    }

    @Test
    void masksOddAddresses() {
        assertThat(EmailMessage.mask("@rumi.pe")).isEqualTo("***");
        assertThat(EmailMessage.mask("sin-arroba")).isEqualTo("***");
        assertThat(EmailMessage.mask(null)).isEqualTo("***");
    }

    @Test
    void requiresEveryPart() {
        assertThatThrownBy(() -> new EmailMessage("a@rumi.pe", "Asunto", "<p>x</p>", "x", " "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
