package com.rumi.iam.infrastructure.email;

import com.rumi.iam.domain.service.EmailAttachment;
import com.rumi.iam.domain.service.EmailMessage;
import com.rumi.iam.domain.service.EmailSendException;
import com.rumi.iam.domain.service.EmailSendException.Outcome;
import com.rumi.iam.domain.service.EmailSender;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.MimeMessageHelper;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.AccountSuspendedException;
import software.amazon.awssdk.services.sesv2.model.BadRequestException;
import software.amazon.awssdk.services.sesv2.model.LimitExceededException;
import software.amazon.awssdk.services.sesv2.model.MailFromDomainNotVerifiedException;
import software.amazon.awssdk.services.sesv2.model.MessageRejectedException;
import software.amazon.awssdk.services.sesv2.model.MessageTag;
import software.amazon.awssdk.services.sesv2.model.NotFoundException;
import software.amazon.awssdk.services.sesv2.model.EmailContent;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.SendingPausedException;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;
import software.amazon.awssdk.services.sesv2.model.TooManyRequestsException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * EmailSender over Amazon SES v2 (rumi.email.provider=ses). The client comes from EmailConfiguration: region
 * us-east-1 by default, credentials from the default AWS chain (environment, profile or the role of the
 * instance; never in the code), call timeouts and no SDK retries (EmailDeliveryService retries). A message without
 * attachments goes as simple content; one with attachments (the PDF of an email of the platform) goes as a raw MIME
 * message built here. Failures:
 * <ul>
 *   <li>throttling (TooManyRequests), a 5xx answer or no connection: TRANSIENT;</li>
 *   <li>rejected message, unverified sender, suspended or paused account, daily quota, bad request: PERMANENT;</li>
 *   <li>a timeout once the request was sent, or anything else: UNKNOWN (SES may have taken it and has no
 *       idempotency key, so a retry could deliver it twice).</li>
 * </ul>
 */
public class SesEmailSender implements EmailSender {

    static final String KEY_TAG = "rumi-idempotency-key";

    private final SesV2Client client;
    private final String from;
    private final String configurationSet;

    public SesEmailSender(SesV2Client client, String from, String configurationSet) {
        this.client = client;
        this.from = from;
        this.configurationSet = configurationSet == null || configurationSet.isBlank() ? null : configurationSet;
    }

    @Override
    public String send(EmailMessage message) {
        SendEmailRequest request = SendEmailRequest.builder()
                .fromEmailAddress(from)
                .destination(destination -> destination.toAddresses(message.to()))
                .content(message.attachments().isEmpty() ? simple(message) : raw(message))
                .emailTags(MessageTag.builder().name(KEY_TAG).value(tagValue(message.idempotencyKey())).build())
                .configurationSetName(configurationSet)
                .build();
        try {
            return client.sendEmail(request).messageId();
        } catch (TooManyRequestsException throttled) {
            throw new EmailSendException(Outcome.TRANSIENT, "SES throttled the request", throttled);
        } catch (MessageRejectedException | MailFromDomainNotVerifiedException | AccountSuspendedException
                 | SendingPausedException | LimitExceededException | BadRequestException
                 | NotFoundException rejected) {
            throw new EmailSendException(Outcome.PERMANENT, "SES rejected the email: "
                    + rejected.getClass().getSimpleName(), rejected);
        } catch (SesV2Exception other) {
            Outcome outcome = other.statusCode() >= 500 ? Outcome.TRANSIENT : Outcome.PERMANENT;
            throw new EmailSendException(outcome, "SES answered " + other.statusCode(), other);
        } catch (ApiCallTimeoutException | ApiCallAttemptTimeoutException timeout) {
            throw new EmailSendException(Outcome.UNKNOWN, "SES did not answer in time", timeout);
        } catch (SdkClientException client) {
            if (hasCause(client, ConnectException.class) || hasCause(client, UnknownHostException.class)) {
                throw new EmailSendException(Outcome.TRANSIENT, "SES not reachable", client);
            }
            throw new EmailSendException(Outcome.UNKNOWN, "SES client failure", client);
        }
    }

    private static EmailContent simple(EmailMessage message) {
        String charset = StandardCharsets.UTF_8.name();
        return EmailContent.builder()
                .simple(simple -> simple
                        .subject(subject -> subject.data(message.subject()).charset(charset))
                        .body(body -> body
                                .html(html -> html.data(message.htmlBody()).charset(charset))
                                .text(text -> text.data(message.textBody()).charset(charset))))
                .build();
    }

    /** The whole MIME message (headers, both bodies and the attachments), as SES expects raw content. */
    private EmailContent raw(EmailMessage message) {
        try {
            MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()));
            MimeMessageHelper helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(message.to());
            helper.setSubject(message.subject());
            helper.setText(message.textBody(), message.htmlBody());
            for (EmailAttachment attachment : message.attachments()) {
                helper.addAttachment(attachment.filename(), new ByteArrayResource(attachment.content()),
                        attachment.contentType());
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            mime.writeTo(bytes);
            return EmailContent.builder()
                    .raw(raw -> raw.data(SdkBytes.fromByteArray(bytes.toByteArray())))
                    .build();
        } catch (MessagingException | IOException invalid) {
            throw new EmailSendException(Outcome.PERMANENT, "The message could not be built", invalid);
        }
    }

    /** Tag values allow only letters, digits, '_' and '-'. */
    static String tagValue(String idempotencyKey) {
        String value = idempotencyKey.replaceAll("[^A-Za-z0-9_-]", "-");
        return value.length() <= 256 ? value : value.substring(0, 256);
    }

    private static boolean hasCause(Throwable failure, Class<? extends Throwable> type) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return true;
            }
        }
        return false;
    }
}
