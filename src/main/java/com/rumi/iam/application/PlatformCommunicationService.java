package com.rumi.iam.application;

import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.repository.AuditEntryRepository;
import com.rumi.iam.domain.repository.PlatformUserDirectory;
import com.rumi.iam.domain.repository.UserRepository;
import com.rumi.iam.domain.service.EmailAttachment;
import com.rumi.iam.domain.service.EmailRecipient;
import com.rumi.iam.domain.service.PlatformEmail;
import com.rumi.iam.domain.service.PlatformEmailNotifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Emails of the platform (T10e-a): a PLATFORM_ADMIN writes to one user or to every active user of a role, with at most
 * one PDF of up to 5 MB. PLATFORM_SUPPORT does not send. Every send needs a reason and leaves one audit entry per
 * recipient with ids and sizes only: never the subject, the body or the file, which also never reach a log.
 * <p>
 * The PDF is checked by its type and by its first bytes ({@code %PDF-}); its name is reduced to a safe base name. The
 * emails leave after the transaction commits, through the EmailSender port (Mailpit in local, Amazon SES in the
 * cloud), each one at most once.
 */
@Service
public class PlatformCommunicationService {

    public static final String EMAIL_SENT = "PLATFORM_EMAIL_SENT";
    public static final int MAX_SUBJECT_LENGTH = 150;
    public static final int MAX_BODY_LENGTH = 5_000;
    public static final long MAX_ATTACHMENT_BYTES = 5L * 1024 * 1024;
    static final String PDF = "application/pdf";
    static final int MAX_FILENAME_LENGTH = 100;
    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final int PAGE_SIZE = 100;
    private static final Logger LOGGER = LoggerFactory.getLogger(PlatformCommunicationService.class);

    private final UserRepository users;
    private final PlatformUserDirectory directory;
    private final PlatformEmailNotifier notifier;
    private final AuditEntryRepository audit;
    private final int maxRecipients;
    private final Clock clock;

    public PlatformCommunicationService(UserRepository users, PlatformUserDirectory directory,
                                        PlatformEmailNotifier notifier, AuditEntryRepository audit,
                                        @Value("${rumi.platform.email.max-recipients:200}") int maxRecipients,
                                        Clock clock) {
        this.users = users;
        this.directory = directory;
        this.notifier = notifier;
        this.audit = audit;
        this.maxRecipients = maxRecipients;
        this.clock = clock;
    }

    @Transactional
    public PlatformEmailReceipt sendEmail(PlatformActor actor, SendPlatformEmailCommand command) {
        actor.requireAdmin();
        String reason = PlatformAccountService.requireReason(command.reason());
        String subject = subject(command.subject());
        String body = body(command.body());
        EmailAttachment attachment = attachment(command.attachment());
        Instant now = clock.instant();
        List<EmailRecipient> recipients = recipients(command, now);

        PlatformEmail email = new PlatformEmail(UUID.randomUUID(), subject, body, attachment);
        for (EmailRecipient recipient : recipients) {
            audit.add(AuditEntry.iamAction(actor.userId(), actor.role(), recipient.userId(), EMAIL_SENT, reason,
                    details(email, command, recipients.size()), now));
        }
        notifier.send(recipients, email);
        LOGGER.info("{} {} to {} recipient(s) by {} {}", EMAIL_SENT, email.messageId(), recipients.size(),
                actor.role(), actor.userId());
        return new PlatformEmailReceipt(email.messageId(), recipients.size());
    }

    private List<EmailRecipient> recipients(SendPlatformEmailCommand command, Instant now) {
        if ((command.userId() == null) == (command.role() == null)) {
            throw new IllegalArgumentException("Send to exactly one of userId or role");
        }
        if (command.userId() != null) {
            User user = users.findById(command.userId())
                    .orElseThrow(() -> new UserNotFoundException(command.userId()));
            if (user.statusAt(now) != UserStatus.ACTIVE) {
                throw new PlatformActionConflictException("Only an active account receives emails of the platform; "
                        + "the user is " + user.statusAt(now));
            }
            return List.of(new EmailRecipient(user.getId(), user.getEmail().value(), user.getFullName()));
        }
        if (command.role() != Role.ADMINISTRATOR && command.role() != Role.RESIDENT) {
            throw new IllegalArgumentException("role must be ADMINISTRATOR or RESIDENT");
        }
        List<EmailRecipient> group = new ArrayList<>();
        for (int page = 0; ; page++) {
            PlatformUserDirectory.UserPage rows = directory.search(new PlatformUserDirectory.UserQuery(null,
                    command.role(), UserStatus.ACTIVE, null, PlatformUserDirectory.Sort.CREATED_AT, true, page,
                    PAGE_SIZE), now);
            if (rows.totalElements() > maxRecipients) {
                throw new IllegalArgumentException("The group has " + rows.totalElements() + " users; an email of "
                        + "the platform reaches at most " + maxRecipients);
            }
            rows.items().forEach(row -> group.add(new EmailRecipient(row.id(), row.email(), row.fullName())));
            if (rows.items().size() < PAGE_SIZE || group.size() >= rows.totalElements()) {
                break;
            }
        }
        if (group.isEmpty()) {
            throw new PlatformActionConflictException("No active user has the role " + command.role());
        }
        return List.copyOf(group);
    }

    private static Map<String, Object> details(PlatformEmail email, SendPlatformEmailCommand command,
                                               int recipients) {
        Map<String, Object> details = new HashMap<>();
        details.put("messageId", email.messageId().toString());
        details.put("recipients", recipients);
        details.put("channel", "EMAIL");
        if (command.role() != null) {
            details.put("group", command.role().name());
        }
        details.put("attachment", email.attachment() != null);
        if (email.attachment() != null) {
            details.put("attachmentBytes", email.attachment().size());
        }
        return details;
    }

    static String subject(String subject) {
        String trimmed = subject == null ? "" : subject.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_SUBJECT_LENGTH) {
            throw new IllegalArgumentException("A subject of 1 to " + MAX_SUBJECT_LENGTH + " characters is required");
        }
        if (trimmed.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("The subject must be a single line without control characters");
        }
        return trimmed;
    }

    static String body(String body) {
        String trimmed = body == null ? "" : body.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_BODY_LENGTH) {
            throw new IllegalArgumentException("A body of 1 to " + MAX_BODY_LENGTH + " characters is required");
        }
        return trimmed;
    }

    static EmailAttachment attachment(SendPlatformEmailCommand.Upload upload) {
        if (upload == null || upload.content() == null || upload.content().length == 0) {
            return null;
        }
        String type = upload.contentType() == null ? "" : upload.contentType().trim().toLowerCase(Locale.ROOT);
        if (!PDF.equals(type) || !startsWithPdfSignature(upload.content())) {
            throw new IllegalArgumentException("The attachment must be a PDF");
        }
        if (upload.content().length > MAX_ATTACHMENT_BYTES) {
            throw new IllegalArgumentException("The attachment must have at most " + MAX_ATTACHMENT_BYTES + " bytes");
        }
        return new EmailAttachment(filename(upload.filename()), PDF, upload.content());
    }

    /** Keeps the base name with safe characters only and the .pdf extension: no path, header or script in it. */
    static String filename(String original) {
        String name = original == null ? "" : original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).strip();
        if (name.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            name = name.substring(0, name.length() - 4);
        }
        name = name.replaceAll("[^A-Za-z0-9._ -]", "_").replaceAll("^[._ ]+", "");
        if (name.isBlank()) {
            name = "documento";
        }
        if (name.length() > MAX_FILENAME_LENGTH - 4) {
            name = name.substring(0, MAX_FILENAME_LENGTH - 4);
        }
        return name + ".pdf";
    }

    private static boolean startsWithPdfSignature(byte[] content) {
        if (content.length < PDF_SIGNATURE.length) {
            return false;
        }
        for (int i = 0; i < PDF_SIGNATURE.length; i++) {
            if (content[i] != PDF_SIGNATURE[i]) {
                return false;
            }
        }
        return true;
    }
}
