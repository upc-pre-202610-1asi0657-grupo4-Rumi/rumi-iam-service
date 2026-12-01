package com.rumi.iam.application;

import com.rumi.iam.MutableClock;
import com.rumi.iam.UserFixtures;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.repository.PlatformUserDirectory;
import com.rumi.iam.domain.service.EmailRecipient;
import com.rumi.iam.domain.service.PlatformEmail;
import com.rumi.iam.domain.service.PlatformEmailNotifier;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformCommunicationServiceTest {

    private static final PlatformActor ADMIN = new PlatformActor(UUID.randomUUID(), Role.PLATFORM_ADMIN);
    private static final PlatformActor SUPPORT = new PlatformActor(UUID.randomUUID(), Role.PLATFORM_SUPPORT);
    private static final String REASON = "Aviso del simulacro nacional (ticket 1350)";
    private static final byte[] PDF = "%PDF-1.7\n% Rumi\n1 0 obj << >> endobj\n%%EOF\n"
            .getBytes(StandardCharsets.US_ASCII);

    private final MutableClock clock = new MutableClock(UserFixtures.CREATED_AT);
    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final GroupDirectory directory = new GroupDirectory();
    private final CapturingNotifier notifier = new CapturingNotifier();
    private final List<AuditEntry> audit = new ArrayList<>();
    private final PlatformCommunicationService service = new PlatformCommunicationService(users, directory,
            notifier, audit::add, 200, clock);

    private User activeAdministrator() {
        return users.save(UserFixtures.administrator());
    }

    private static SendPlatformEmailCommand toUser(UUID userId, SendPlatformEmailCommand.Upload attachment) {
        return new SendPlatformEmailCommand(userId, null, "Simulacro del 5 de diciembre",
                "Hola.\nEl viernes a las 10:00 hay simulacro.", REASON, attachment);
    }

    private static SendPlatformEmailCommand.Upload pdf(String filename) {
        return new SendPlatformEmailCommand.Upload(filename, "application/pdf", PDF);
    }

    @Test
    void anAdminEmailsAUserWithAPdfAndEachRecipientIsAudited() {
        User user = activeAdministrator();

        PlatformEmailReceipt receipt = service.sendEmail(ADMIN, toUser(user.getId(), pdf("Plan de simulacro.pdf")));

        assertThat(receipt.recipients()).isEqualTo(1);
        assertThat(notifier.recipients).extracting(EmailRecipient::userId).containsExactly(user.getId());
        assertThat(notifier.recipients.get(0).email()).isEqualTo(UserFixtures.EMAIL);
        PlatformEmail email = notifier.email;
        assertThat(email.messageId()).isEqualTo(receipt.messageId());
        assertThat(email.subject()).isEqualTo("Simulacro del 5 de diciembre");
        assertThat(email.body()).isEqualTo("Hola.\nEl viernes a las 10:00 hay simulacro.");
        assertThat(email.attachment().filename()).isEqualTo("Plan de simulacro.pdf");
        assertThat(email.attachment().contentType()).isEqualTo("application/pdf");
        assertThat(email.attachment().content()).isEqualTo(PDF);

        assertThat(audit).singleElement().satisfies(entry -> {
            assertThat(entry.type()).isEqualTo("PLATFORM_EMAIL_SENT");
            assertThat(entry.actorId()).isEqualTo(ADMIN.userId());
            assertThat(entry.actorRole()).isEqualTo(Role.PLATFORM_ADMIN);
            assertThat(entry.subjectUserId()).isEqualTo(user.getId());
            assertThat(entry.reason()).isEqualTo(REASON);
            assertThat(entry.details()).containsEntry("messageId", receipt.messageId().toString())
                    .containsEntry("recipients", 1)
                    .containsEntry("channel", "EMAIL")
                    .containsEntry("attachment", true)
                    .containsEntry("attachmentBytes", PDF.length);
            assertThat(entry.details().toString()).doesNotContain("Simulacro", "simulacro", UserFixtures.EMAIL);
        });
    }

    @Test
    void theAttachmentIsOptional() {
        User user = activeAdministrator();

        service.sendEmail(ADMIN, toUser(user.getId(), null));

        assertThat(notifier.email.attachment()).isNull();
        assertThat(audit.get(0).details()).containsEntry("attachment", false).doesNotContainKey("attachmentBytes");
    }

    @Test
    void supportDoesNotSendAndNothingIsAuditedOrSent() {
        User user = activeAdministrator();

        assertThatThrownBy(() -> service.sendEmail(SUPPORT, toUser(user.getId(), null)))
                .isInstanceOf(PlatformAccessDeniedException.class);
        assertThat(audit).isEmpty();
        assertThat(notifier.email).isNull();
    }

    @Test
    void aReasonIsRequired() {
        User user = activeAdministrator();

        assertThatThrownBy(() -> service.sendEmail(ADMIN, new SendPlatformEmailCommand(user.getId(), null,
                "Asunto", "Cuerpo", "corto", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A reason of 10 to 500 characters is required");
    }

    @Test
    void exactlyOneOfUserOrRoleNamesTheRecipients() {
        User user = activeAdministrator();

        assertThatThrownBy(() -> service.sendEmail(ADMIN, new SendPlatformEmailCommand(user.getId(),
                Role.RESIDENT, "Asunto", "Cuerpo", REASON, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Send to exactly one of userId or role");
        assertThatThrownBy(() -> service.sendEmail(ADMIN, new SendPlatformEmailCommand(null, null, "Asunto",
                "Cuerpo", REASON, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.sendEmail(ADMIN, new SendPlatformEmailCommand(null,
                Role.PLATFORM_SUPPORT, "Asunto", "Cuerpo", REASON, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("role must be ADMINISTRATOR or RESIDENT");
    }

    @Test
    void onlyAPdfOfUpToFiveMegabytesIsAttached() {
        User user = activeAdministrator();

        assertThatThrownBy(() -> service.sendEmail(ADMIN, toUser(user.getId(),
                new SendPlatformEmailCommand.Upload("foto.png", "image/png", PDF))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The attachment must be a PDF");
        assertThatThrownBy(() -> service.sendEmail(ADMIN, toUser(user.getId(),
                new SendPlatformEmailCommand.Upload("falso.pdf", "application/pdf",
                        "MZ not a pdf".getBytes(StandardCharsets.US_ASCII)))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The attachment must be a PDF");
        byte[] large = Arrays.copyOf(PDF, (int) PlatformCommunicationService.MAX_ATTACHMENT_BYTES + 1);
        assertThatThrownBy(() -> service.sendEmail(ADMIN, toUser(user.getId(),
                new SendPlatformEmailCommand.Upload("grande.pdf", "application/pdf", large))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The attachment must have at most 5242880 bytes");
        assertThat(audit).isEmpty();
    }

    @Test
    void theNameOfThePdfIsReducedToASafeBaseName() {
        assertThat(PlatformCommunicationService.filename("C:\\Users\\ana\\Plan 2026.PDF")).isEqualTo("Plan 2026.pdf");
        assertThat(PlatformCommunicationService.filename("../../etc/passwd")).isEqualTo("passwd.pdf");
        assertThat(PlatformCommunicationService.filename("aviso\r\nBcc: x@y.z.pdf")).isEqualTo("aviso__Bcc_ x_y.z.pdf");
        assertThat(PlatformCommunicationService.filename("<script>.pdf")).isEqualTo("script_.pdf");
        assertThat(PlatformCommunicationService.filename(null)).isEqualTo("documento.pdf");
        assertThat(PlatformCommunicationService.filename("a".repeat(300) + ".pdf")).hasSize(100).endsWith(".pdf");
    }

    @Test
    void theSubjectIsOneLineAndTheTextsHaveLimits() {
        User user = activeAdministrator();

        assertThatThrownBy(() -> service.sendEmail(ADMIN, new SendPlatformEmailCommand(user.getId(), null,
                "Asunto\r\nBcc: otro@rumi.pe", "Cuerpo", REASON, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The subject must be a single line without control characters");
        assertThatThrownBy(() -> service.sendEmail(ADMIN, new SendPlatformEmailCommand(user.getId(), null,
                "x".repeat(151), "Cuerpo", REASON, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.sendEmail(ADMIN, new SendPlatformEmailCommand(user.getId(), null,
                "Asunto", " ", REASON, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A body of 1 to 5000 characters is required");
    }

    @Test
    void anUnknownOrInactiveUserGetsNothing() {
        assertThatThrownBy(() -> service.sendEmail(ADMIN, toUser(UUID.randomUUID(), null)))
                .isInstanceOf(UserNotFoundException.class);

        User suspended = users.save(activeAdministrator().suspend());
        assertThatThrownBy(() -> service.sendEmail(ADMIN, toUser(suspended.getId(), null)))
                .isInstanceOf(PlatformActionConflictException.class);
        assertThat(audit).isEmpty();
    }

    @Test
    void anEmailToARoleReachesItsActiveUsersPageByPage() {
        directory.rows = IntStream.range(0, 150).mapToObj(i -> row("res" + i + "@rumi.pe")).toList();

        PlatformEmailReceipt receipt = service.sendEmail(ADMIN, new SendPlatformEmailCommand(null, Role.RESIDENT,
                "Corte de agua", "Mañana no habrá agua de 9 a 12.", REASON, null));

        assertThat(receipt.recipients()).isEqualTo(150);
        assertThat(notifier.recipients).hasSize(150);
        assertThat(audit).hasSize(150).allSatisfy(entry -> assertThat(entry.details())
                .containsEntry("group", "RESIDENT").containsEntry("recipients", 150));
        assertThat(directory.queries).extracting(PlatformUserDirectory.UserQuery::page).containsExactly(0, 1);
        assertThat(directory.queries).allSatisfy(query -> {
            assertThat(query.role()).isEqualTo(Role.RESIDENT);
            assertThat(query.status()).isEqualTo(UserStatus.ACTIVE);
        });
    }

    @Test
    void aRoleWithTooManyUsersOrNoneIsRejected() {
        directory.rows = IntStream.range(0, 201).mapToObj(i -> row("res" + i + "@rumi.pe")).toList();
        assertThatThrownBy(() -> service.sendEmail(ADMIN, new SendPlatformEmailCommand(null, Role.RESIDENT,
                "Asunto", "Cuerpo", REASON, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The group has 201 users; an email of the platform reaches at most 200");

        directory.rows = List.of();
        assertThatThrownBy(() -> service.sendEmail(ADMIN, new SendPlatformEmailCommand(null,
                Role.ADMINISTRATOR, "Asunto", "Cuerpo", REASON, null)))
                .isInstanceOf(PlatformActionConflictException.class);
        assertThat(notifier.email).isNull();
    }

    private static PlatformUserDirectory.UserRow row(String email) {
        return new PlatformUserDirectory.UserRow(UUID.randomUUID(), "Residente", email, Role.RESIDENT,
                UserStatus.ACTIVE, UserFixtures.CREATED_AT, null, null);
    }

    private static final class CapturingNotifier implements PlatformEmailNotifier {

        List<EmailRecipient> recipients = List.of();
        PlatformEmail email;

        @Override
        public void send(List<EmailRecipient> recipients, PlatformEmail email) {
            this.recipients = recipients;
            this.email = email;
        }
    }

    private static final class GroupDirectory implements PlatformUserDirectory {

        final List<UserQuery> queries = new ArrayList<>();
        List<UserRow> rows = List.of();

        @Override
        public UserPage search(UserQuery query, Instant now) {
            queries.add(query);
            int from = Math.min(query.page() * query.size(), rows.size());
            int to = Math.min(from + query.size(), rows.size());
            return new UserPage(rows.subList(from, to), query.page(), query.size(), rows.size(), Map.of());
        }

        @Override
        public Summary summary(Instant now, ZoneId zone, int months) {
            return new Summary(0, Map.of(), Map.of(), List.of());
        }

        @Override
        public List<SupportAccount> supportAccounts(Instant now) {
            return List.of();
        }
    }
}
