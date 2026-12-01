package com.rumi.iam.application;

import com.rumi.iam.MutableClock;
import com.rumi.iam.UserFixtures;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.repository.AuditEntryRepository;
import com.rumi.iam.infrastructure.tokenversion.InMemoryTokenVersionStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformAccountServiceTest {

    private static final PlatformActor ADMIN = new PlatformActor(UUID.randomUUID(), Role.PLATFORM_ADMIN);
    private static final PlatformActor SUPPORT = new PlatformActor(UUID.randomUUID(), Role.PLATFORM_SUPPORT);
    private static final String REASON = "The user asked to close every session (ticket 1234)";

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final InMemoryTokenVersionStore tokenVersions = new InMemoryTokenVersionStore();
    private final List<AuditEntry> audit = new ArrayList<>();
    private final MutableClock clock = new MutableClock(UserFixtures.CREATED_AT);
    private final AuditEntryRepository auditRepository = audit::add;
    private final RecordingIamEventOutbox outbox = new RecordingIamEventOutbox();
    private PlatformAccountService service;

    @BeforeEach
    void createService() {
        service = new PlatformAccountService(users, auditRepository, tokenVersions, new UserProfilePublisher(outbox),
                clock);
        users.save(UserFixtures.administrator());
    }

    @Test
    void revokingTheSessionsRaisesTheTokenVersionPublishesItAndAuditsTheReason() {
        service.revokeSessions(ADMIN, UserFixtures.USER_ID, REASON);

        assertThat(users.findById(UserFixtures.USER_ID).orElseThrow().getAccount().tokenVersion()).isEqualTo(1);
        assertThat(tokenVersions.versionOf(UserFixtures.USER_ID)).contains(1);
        assertThat(audit).singleElement().satisfies(entry -> {
            assertThat(entry.type()).isEqualTo("PLATFORM_SESSIONS_REVOKED");
            assertThat(entry.actorId()).isEqualTo(ADMIN.userId());
            assertThat(entry.actorRole()).isEqualTo(Role.PLATFORM_ADMIN);
            assertThat(entry.subjectUserId()).isEqualTo(UserFixtures.USER_ID);
            assertThat(entry.reason()).isEqualTo(REASON);
            assertThat(entry.details()).containsEntry("tokenVersion", 1).doesNotContainValue(UserFixtures.EMAIL);
        });
    }

    @Test
    void suspendingAndReactivating() {
        service.suspend(ADMIN, UserFixtures.USER_ID, REASON);
        User suspended = users.findById(UserFixtures.USER_ID).orElseThrow();
        assertThat(suspended.getAccount().status()).isEqualTo(UserStatus.SUSPENDED);
        assertThat(tokenVersions.versionOf(UserFixtures.USER_ID)).contains(1);
        assertThatThrownBy(() -> service.suspend(ADMIN, UserFixtures.USER_ID, REASON))
                .isInstanceOf(PlatformActionConflictException.class);

        service.reactivate(ADMIN, UserFixtures.USER_ID, REASON);
        assertThat(users.findById(UserFixtures.USER_ID).orElseThrow().isActiveAt(clock.instant())).isTrue();
        assertThat(audit).extracting(AuditEntry::type)
                .containsExactly("PLATFORM_USER_SUSPENDED", "PLATFORM_USER_REACTIVATED");
        assertThat(outbox.profiles).extracting(event -> event.status())
                .as("Building learns each change of status").containsExactly("SUSPENDED", "ACTIVE");
    }

    @Test
    void revokingTheSessionsDoesNotChangeTheProfile() {
        service.revokeSessions(ADMIN, UserFixtures.USER_ID, REASON);

        assertThat(outbox.profiles).isEmpty();
    }

    @Test
    void supportCannotDoCriticalActions() {
        assertThatThrownBy(() -> service.revokeSessions(SUPPORT, UserFixtures.USER_ID, REASON))
                .isInstanceOf(PlatformAccessDeniedException.class);
        assertThatThrownBy(() -> service.suspend(SUPPORT, UserFixtures.USER_ID, REASON))
                .isInstanceOf(PlatformAccessDeniedException.class);
        assertThatThrownBy(() -> service.reactivate(SUPPORT, UserFixtures.USER_ID, REASON))
                .isInstanceOf(PlatformAccessDeniedException.class);
        assertThat(audit).isEmpty();
    }

    @Test
    void everyActionNeedsAReasonAndNotOnOnesOwnAccount() {
        assertThatThrownBy(() -> service.suspend(ADMIN, UserFixtures.USER_ID, "short"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.revokeSessions(ADMIN, ADMIN.userId(), REASON))
                .isInstanceOf(PlatformActionConflictException.class);
        assertThatThrownBy(() -> service.revokeSessions(ADMIN, UUID.randomUUID(), REASON))
                .isInstanceOf(UserNotFoundException.class);
        assertThat(audit).isEmpty();
    }

    @Test
    void theSupportAccountsWhoseAccessEndedExpireAndLoseTheirTokens() {
        User support = users.save(User.registerPlatformSupport(UUID.randomUUID(), new EmailAddress("soporte@rumi.pe"),
                "Soporte Rumi", UserFixtures.PASSWORD_HASH, clock.instant().plus(Duration.ofDays(1)), clock.instant()));

        assertThat(service.expireSupportAccounts()).isZero();
        clock.advance(Duration.ofDays(1));
        assertThat(service.expireSupportAccounts()).isEqualTo(1);

        assertThat(users.findById(support.getId()).orElseThrow().getAccount().status()).isEqualTo(UserStatus.EXPIRED);
        assertThat(tokenVersions.versionOf(support.getId())).contains(1);
        assertThat(audit).singleElement().satisfies(entry -> {
            assertThat(entry.type()).isEqualTo("PLATFORM_SUPPORT_ACCESS_EXPIRED");
            assertThat(entry.actorId()).isNull();
        });
    }

    @Test
    void anAdministratorOrResidentIsNoPlatformActor() {
        UUID userId = UUID.randomUUID();
        assertThatThrownBy(() -> new PlatformActor(userId, Role.ADMINISTRATOR))
                .isInstanceOf(PlatformAccessDeniedException.class);
        assertThatThrownBy(() -> new PlatformActor(userId, Role.RESIDENT))
                .isInstanceOf(PlatformAccessDeniedException.class);
    }
}
