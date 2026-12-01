package com.rumi.iam.infrastructure.email;

import com.rumi.iam.domain.service.EmailAttachment;
import jakarta.activation.DataHandler;
import jakarta.mail.MessagingException;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.util.ByteArrayDataSource;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.util.List;

/**
 * Adds the attachments of an email to a multipart message, always in base64. Left to its own rules, JavaMail sends a
 * file that looks like text (a PDF can be plain ASCII) in 7bit and rewrites its line breaks as CRLF, which breaks the
 * file; base64 keeps every byte.
 */
final class MimeAttachments {

    static final String BASE64 = "base64";

    private MimeAttachments() {
    }

    static void addTo(MimeMessageHelper helper, List<EmailAttachment> attachments) throws MessagingException {
        for (EmailAttachment attachment : attachments) {
            MimeBodyPart part = new MimeBodyPart();
            part.setDataHandler(new DataHandler(new ByteArrayDataSource(attachment.content(),
                    attachment.contentType())));
            part.setFileName(attachment.filename());
            part.setDisposition(Part.ATTACHMENT);
            part.setHeader("Content-Transfer-Encoding", BASE64);
            helper.getRootMimeMultipart().addBodyPart(part);
        }
    }
}
