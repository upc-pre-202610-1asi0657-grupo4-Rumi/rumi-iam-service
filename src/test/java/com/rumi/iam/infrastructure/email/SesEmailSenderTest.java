package com.rumi.iam.infrastructure.email;

import com.rumi.iam.domain.service.EmailMessage;
import com.rumi.iam.domain.service.EmailSendException;
import com.rumi.iam.domain.service.EmailSendException.Outcome;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.MessageRejectedException;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.SendEmailResponse;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;
import software.amazon.awssdk.services.sesv2.model.TooManyRequestsException;

import java.net.ConnectException;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SesEmailSenderTest {

    static final EmailMessage MESSAGE = new EmailMessage("ana.torres@rumi.pe", "Restablece tu contraseña de Rumi",
            "<p>Hola</p>", "Hola", "password-reset:7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f");

    private final SesV2Client client = mock(SesV2Client.class);

    @Test
    void sendsASimpleHtmlAndTextEmailInUtf8() {
        when(client.sendEmail(any(SendEmailRequest.class)))
                .thenReturn(SendEmailResponse.builder().messageId("ses-message-1").build());

        String messageId = new SesEmailSender(client, "Rumi <no-reply@rumi.pe>", "rumi-emails").send(MESSAGE);

        assertThat(messageId).isEqualTo("ses-message-1");
        ArgumentCaptor<SendEmailRequest> request = ArgumentCaptor.forClass(SendEmailRequest.class);
        verify(client).sendEmail(request.capture());
        SendEmailRequest sent = request.getValue();
        assertThat(sent.fromEmailAddress()).isEqualTo("Rumi <no-reply@rumi.pe>");
        assertThat(sent.destination().toAddresses()).containsExactly("ana.torres@rumi.pe");
        assertThat(sent.content().simple().subject().data()).isEqualTo("Restablece tu contraseña de Rumi");
        assertThat(sent.content().simple().subject().charset()).isEqualTo("UTF-8");
        assertThat(sent.content().simple().body().html().data()).isEqualTo("<p>Hola</p>");
        assertThat(sent.content().simple().body().text().data()).isEqualTo("Hola");
        assertThat(sent.configurationSetName()).isEqualTo("rumi-emails");
        assertThat(sent.emailTags()).singleElement().satisfies(tag -> {
            assertThat(tag.name()).isEqualTo("rumi-idempotency-key");
            assertThat(tag.value()).isEqualTo("password-reset-7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f");
        });
    }

    @Test
    void anEmailWithAPdfGoesAsARawMimeMessage() throws Exception {
        when(client.sendEmail(any(SendEmailRequest.class)))
                .thenReturn(SendEmailResponse.builder().messageId("ses-message-2").build());
        byte[] pdf = "%PDF-1.7\n%%EOF\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        EmailMessage withPdf = new EmailMessage("ana.torres@rumi.pe", "Simulacro del 5 de diciembre",
                "<p>Hola</p>", "Hola", "platform-email:1:2", java.util.List.of(
                        new com.rumi.iam.domain.service.EmailAttachment("Plan de simulacro.pdf", "application/pdf",
                                pdf)));

        new SesEmailSender(client, "Rumi <no-reply@rumi.pe>", null).send(withPdf);

        ArgumentCaptor<SendEmailRequest> request = ArgumentCaptor.forClass(SendEmailRequest.class);
        verify(client).sendEmail(request.capture());
        SendEmailRequest sent = request.getValue();
        assertThat(sent.content().simple()).isNull();
        assertThat(sent.destination().toAddresses()).containsExactly("ana.torres@rumi.pe");
        jakarta.mail.internet.MimeMessage mime = new jakarta.mail.internet.MimeMessage(
                jakarta.mail.Session.getInstance(new java.util.Properties()),
                sent.content().raw().data().asInputStream());
        assertThat(mime.getSubject()).isEqualTo("Simulacro del 5 de diciembre");
        assertThat(mime.getFrom()[0].toString()).isEqualTo("Rumi <no-reply@rumi.pe>");
        String raw = sent.content().raw().data().asUtf8String();
        assertThat(raw).contains("application/pdf").contains("Plan de simulacro.pdf")
                .contains("Content-Transfer-Encoding: base64");
    }

    @Test
    void theConfigurationSetIsOptional() {
        when(client.sendEmail(any(SendEmailRequest.class)))
                .thenReturn(SendEmailResponse.builder().messageId("ses-message-1").build());

        new SesEmailSender(client, "no-reply@rumi.pe", " ").send(MESSAGE);

        ArgumentCaptor<SendEmailRequest> request = ArgumentCaptor.forClass(SendEmailRequest.class);
        verify(client).sendEmail(request.capture());
        assertThat(request.getValue().configurationSetName()).isNull();
    }

    @Test
    void throttlingIsTransient() {
        expect(TooManyRequestsException.builder().statusCode(429).message("throttled").build(), Outcome.TRANSIENT);
    }

    @Test
    void aServerErrorIsTransient() {
        expect(SesV2Exception.builder().statusCode(503).message("unavailable").build(), Outcome.TRANSIENT);
    }

    @Test
    void aRejectedMessageIsPermanent() {
        expect(MessageRejectedException.builder().statusCode(400).message("Email address is not verified").build(),
                Outcome.PERMANENT);
    }

    @Test
    void noConnectionIsTransient() {
        expect(SdkClientException.builder().message("Unable to execute HTTP request")
                .cause(new ConnectException("Connection refused")).build(), Outcome.TRANSIENT);
    }

    @Test
    void aTimeoutIsUnknownBecauseSesMayHaveTakenTheEmail() {
        expect(ApiCallAttemptTimeoutException.builder().message("timeout").build(), Outcome.UNKNOWN);
    }

    @Test
    void theClientUsesTheConfiguredRegionAndNoStaticKeys() {
        EmailProperties properties = new EmailProperties("ses", "no-reply@rumi.pe", null, null,
                new EmailProperties.Ses(null, null, Duration.ofSeconds(10), Duration.ofSeconds(5)));

        try (SesV2Client configured = new EmailConfiguration().sesV2Client(properties)) {
            assertThat(configured.serviceClientConfiguration().region()).isEqualTo(Region.US_EAST_1);
            assertThat(configured.serviceClientConfiguration().credentialsProvider().getClass().getSimpleName())
                    .isEqualTo("DefaultCredentialsProvider");
        }
    }

    @Test
    void tagValuesOnlyKeepAllowedCharacters() {
        assertThat(SesEmailSender.tagValue("password-reset:abc/1")).isEqualTo("password-reset-abc-1");
    }

    private void expect(RuntimeException failure, Outcome outcome) {
        when(client.sendEmail(any(SendEmailRequest.class))).thenThrow(failure);

        assertThatThrownBy(() -> new SesEmailSender(client, "no-reply@rumi.pe", null).send(MESSAGE))
                .isInstanceOfSatisfying(EmailSendException.class,
                        thrown -> assertThat(thrown.outcome()).isEqualTo(outcome));
    }
}
