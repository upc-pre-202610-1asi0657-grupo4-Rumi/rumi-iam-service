package com.rumi.iam.application;

import com.rumi.iam.MutableClock;
import com.rumi.iam.UserFixtures;
import com.rumi.iam.domain.model.AlertPhone;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.DevicePlatform;
import com.rumi.iam.domain.model.DeviceToken;
import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.model.UserSubscription;
import com.rumi.iam.domain.repository.PlatformUserDirectory;
import com.rumi.iam.domain.repository.UserSubscriptionRepository;
import com.rumi.iam.infrastructure.tokenversion.InMemoryTokenVersionStore;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformUserServiceTest {

    private static final PlatformActor ADMIN = new PlatformActor(UUID.randomUUID(), Role.PLATFORM_ADMIN);
    private static final PlatformActor SUPPORT = new PlatformActor(UUID.randomUUID(), Role.PLATFORM_SUPPORT);
    private static final String REASON = "Solicitud del usuario por correo (ticket 1290)";
    private static final String PHONE = "+51987654321";

    private final MutableClock clock = new MutableClock(UserFixtures.CREATED_AT);
    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final InMemoryAlertPhoneRepository phones = new InMemoryAlertPhoneRepository();
    private final InMemoryDeviceTokenRepository devices = new InMemoryDeviceTokenRepository();
    private final InMemoryPasswordResetTokenRepository resetTokens = new InMemoryPasswordResetTokenRepository();
    private final CapturingPasswordResetNotifier links = new CapturingPasswordResetNotifier();
    private final InMemoryTokenVersionStore tokenVersions = new InMemoryTokenVersionStore();
    private final RecordingIamEventOutbox outbox = new RecordingIamEventOutbox();
    private final List<AuditEntry> audit = new ArrayList<>();
    private final RecordingDirectory directory = new RecordingDirectory();
    private final PlatformUserService service = new PlatformUserService(users, directory, new NoSubscriptions(),
            phones, devices, resetTokens, new ResetLinkIssuer(resetTokens, new FakeResetTokenGenerator(), links,
            new PasswordResetPolicy(Duration.ofMinutes(30), 3), Duration.ofHours(72)), new FakePasswordHasher(),
            tokenVersions, new UserProfilePublisher(outbox), new AlertContactPublisher(devices, phones, outbox),
            audit::add, Duration.ofDays(90), clock);

    @Test
    void anAdminCreatesAUserPendingActivationThatGetsItsLink() {
        User created = service.createUser(ADMIN, " Carla.Rojas@Rumi.pe ", "Carla Rojas", Role.ADMINISTRATOR, REASON);

        assertThat(created.getAccount().status()).isEqualTo(UserStatus.PENDING_ACTIVATION);
        assertThat(created.getEmail().value()).isEqualTo("carla.rojas@rumi.pe");
        assertThat(links.last()).hasValueSatisfying(link -> {
            assertThat(link.userId()).isEqualTo(created.getId());
            assertThat(link.activation()).isTrue();
        });
        assertThat(outbox.profiles).singleElement().satisfies(event -> {
            assertThat(event.status()).isEqualTo("PENDING_ACTIVATION");
            assertThat(event.role()).isEqualTo("ADMINISTRATOR");
        });
        assertThat(audit).singleElement().satisfies(entry -> {
            assertThat(entry.type()).isEqualTo("PLATFORM_USER_CREATED");
            assertThat(entry.reason()).isEqualTo(REASON);
            assertThat(entry.details()).containsEntry("role", "ADMINISTRATOR").doesNotContainValue("carla.rojas@rumi.pe");
        });
    }

    @Test
    void onlyAnAdminCreatesAndATakenEmailIsAConflict() {
        assertThatThrownBy(() -> service.createUser(SUPPORT, "x@rumi.pe", "X", Role.RESIDENT, REASON))
                .isInstanceOf(PlatformAccessDeniedException.class);
        users.save(UserFixtures.administrator());
        assertThatThrownBy(() -> service.createUser(ADMIN, UserFixtures.EMAIL, "Otra", Role.RESIDENT, REASON))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
        assertThatThrownBy(() -> service.createUser(ADMIN, "y@rumi.pe", "Y", Role.PLATFORM_ADMIN, REASON))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.createUser(ADMIN, "z@rumi.pe", "Z", Role.RESIDENT, "corto"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(audit).isEmpty();
    }

    @Test
    void aSupportAccountIsUsableAtMostNinetyDays() {
        Instant now = clock.instant();
        User support = service.createSupportAccount(ADMIN, "soporte.lucia@rumi.pe", "Lucia Paredes",
                now.plus(Duration.ofDays(90)), REASON);

        assertThat(support.getRole()).isEqualTo(Role.PLATFORM_SUPPORT);
        assertThat(support.getAccount().status()).isEqualTo(UserStatus.PENDING_ACTIVATION);
        assertThat(audit).extracting(AuditEntry::type).containsExactly("PLATFORM_SUPPORT_ACCOUNT_CREATED");
        assertThatThrownBy(() -> service.createSupportAccount(ADMIN, "otro@rumi.pe", "Otro",
                now.plus(Duration.ofDays(91)), REASON)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.createSupportAccount(ADMIN, "otro@rumi.pe", "Otro", now, REASON))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.supportAccounts(SUPPORT)).isInstanceOf(PlatformAccessDeniedException.class);
    }

    @Test
    void supportCorrectsTheNameAndRemovesTheAlertPhoneButNeverSetsOne() {
        User resident = users.save(UserFixtures.administrator().changeRole(Role.RESIDENT).linkBuilding(UUID.randomUUID()));
        phones.save(AlertPhone.consent(resident.getId(), PHONE, AlertPhone.CONSENT_VERSION, clock.instant()));

        service.update(SUPPORT, resident.getId(), "Ana Maria Torres", true, REASON);

        assertThat(users.findById(resident.getId()).orElseThrow().getFullName()).isEqualTo("Ana Maria Torres");
        assertThat(phones.findByUserId(resident.getId())).isEmpty();
        assertThat(outbox.profiles).extracting(event -> event.fullName()).containsExactly("Ana Maria Torres");
        assertThat(outbox.events).singleElement().satisfies(event -> assertThat(event.phone()).isNull());
        assertThat(audit).singleElement().satisfies(entry -> {
            assertThat(entry.type()).isEqualTo("PLATFORM_USER_UPDATED");
            assertThat(entry.details()).containsEntry("fields", List.of("fullName", "alertPhone"));
            assertThat(entry.details().toString()).doesNotContain("Ana Maria").doesNotContain(PHONE);
        });
        assertThatThrownBy(() -> service.update(SUPPORT, resident.getId(), null, true, REASON))
                .isInstanceOf(PlatformActionConflictException.class);
        assertThatThrownBy(() -> service.update(SUPPORT, resident.getId(), null, false, REASON))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aResetLinkGoesOnlyToAnActiveAccountAndAnActivationLinkOnlyToAPendingOne() {
        User active = users.save(UserFixtures.administrator());

        service.sendPasswordReset(SUPPORT, active.getId(), REASON);

        assertThat(links.last()).hasValueSatisfying(link -> assertThat(link.activation()).isFalse());
        assertThatThrownBy(() -> service.resendActivation(SUPPORT, active.getId(), REASON))
                .isInstanceOf(PlatformActionConflictException.class);
        service.sendPasswordReset(SUPPORT, active.getId(), REASON);
        service.sendPasswordReset(SUPPORT, active.getId(), REASON);
        assertThatThrownBy(() -> service.sendPasswordReset(SUPPORT, active.getId(), REASON))
                .as("at most 3 links per hour").isInstanceOf(PlatformActionConflictException.class);
        assertThat(audit).extracting(AuditEntry::type).containsOnly("PLATFORM_PASSWORD_RESET_SENT").hasSize(3);
    }

    @Test
    void changingTheRoleRevokesTheTokensAndIsNotPossibleInsideABuilding() {
        User administrator = users.save(UserFixtures.administrator());

        service.changeRole(ADMIN, administrator.getId(), Role.RESIDENT, REASON);

        assertThat(users.findById(administrator.getId()).orElseThrow().getRole()).isEqualTo(Role.RESIDENT);
        assertThat(tokenVersions.versionOf(administrator.getId())).contains(1);
        assertThat(audit).singleElement().satisfies(entry -> assertThat(entry.details())
                .containsEntry("roleBefore", "ADMINISTRATOR").containsEntry("roleAfter", "RESIDENT"));
        User member = users.save(new User(UUID.randomUUID(), new EmailAddress("m@rumi.pe"),
                "Miembro", "hash", Role.RESIDENT, Set.of(UUID.randomUUID()), clock.instant()));
        assertThatThrownBy(() -> service.changeRole(ADMIN, member.getId(), Role.ADMINISTRATOR, REASON))
                .isInstanceOf(PlatformActionConflictException.class);
        assertThatThrownBy(() -> service.changeRole(SUPPORT, member.getId(), Role.ADMINISTRATOR, REASON))
                .isInstanceOf(PlatformAccessDeniedException.class);
    }

    @Test
    void anonymizingDeletesThePersonalDataAndTellsTheOtherServices() {
        UUID building = UUID.randomUUID();
        User resident = users.save(new User(UUID.randomUUID(), new EmailAddress("luis@rumi.pe"),
                "Luis Quispe", "hash", Role.RESIDENT, Set.of(building), clock.instant()));
        phones.save(AlertPhone.consent(resident.getId(), PHONE, AlertPhone.CONSENT_VERSION, clock.instant()));
        devices.save(DeviceToken.register(UUID.randomUUID(), resident.getId(), "fcm-token-of-luis", DevicePlatform.WEB,
                clock.instant()));

        service.anonymize(ADMIN, resident.getId(), REASON);

        User anonymized = users.findById(resident.getId()).orElseThrow();
        assertThat(anonymized.getFullName()).isEqualTo("Usuario eliminado");
        assertThat(anonymized.getAccount().status()).isEqualTo(UserStatus.DELETED);
        assertThat(phones.findByUserId(resident.getId())).isEmpty();
        assertThat(devices.findByUserId(resident.getId())).isEmpty();
        assertThat(tokenVersions.versionOf(resident.getId())).contains(1);
        assertThat(outbox.profiles).singleElement().satisfies(event -> {
            assertThat(event.fullName()).isEqualTo("Usuario eliminado");
            assertThat(event.status()).isEqualTo("DELETED");
        });
        assertThat(outbox.events).singleElement().satisfies(event -> {
            assertThat(event.buildingIds()).isEmpty();
            assertThat(event.email()).isNull();
        });
        assertThat(audit).singleElement().satisfies(entry -> {
            assertThat(entry.type()).isEqualTo("PLATFORM_USER_ANONYMIZED");
            assertThat(entry.subjectUserId()).isEqualTo(resident.getId());
        });
    }

    @Test
    void anAdministratorOfABuildingIsNotAnonymized() {
        User administrator = users.save(UserFixtures.administrator().linkBuilding(UUID.randomUUID()));

        assertThatThrownBy(() -> service.anonymize(ADMIN, administrator.getId(), REASON))
                .isInstanceOf(PlatformActionConflictException.class)
                .hasMessageContaining("change its administrator first");
        assertThatThrownBy(() -> service.anonymize(ADMIN, ADMIN.userId(), REASON))
                .isInstanceOf(PlatformActionConflictException.class);
        assertThat(audit).isEmpty();
    }

    @Test
    void readsValidateThePageAndUseLimaForTheSummary() {
        assertThatThrownBy(() -> service.list(SUPPORT, query(0, 101))).isInstanceOf(IllegalArgumentException.class);
        service.list(SUPPORT, query(1, 50));
        service.summary(SUPPORT);

        assertThat(directory.queries).singleElement().satisfies(query -> assertThat(query.page()).isEqualTo(1));
        assertThat(directory.summaryZone).isEqualTo(ZoneId.of("America/Lima"));
        assertThat(directory.summaryMonths).isEqualTo(12);
    }

    @Test
    void theDetailMasksThePhone() {
        User user = users.save(UserFixtures.administrator());
        phones.save(AlertPhone.consent(user.getId(), PHONE, AlertPhone.CONSENT_VERSION, clock.instant()));

        PlatformUserService.UserDetail detail = service.detail(SUPPORT, user.getId());

        assertThat(detail.maskedPhone()).contains("+51******321");
        assertThatThrownBy(() -> service.detail(SUPPORT, UUID.randomUUID())).isInstanceOf(UserNotFoundException.class);
    }

    private static PlatformUserDirectory.UserQuery query(int page, int size) {
        return new PlatformUserDirectory.UserQuery(null, null, null, null, PlatformUserDirectory.Sort.CREATED_AT,
                false, page, size);
    }

    private static final class RecordingDirectory implements PlatformUserDirectory {

        final List<UserQuery> queries = new ArrayList<>();
        ZoneId summaryZone;
        int summaryMonths;

        @Override
        public UserPage search(UserQuery query, Instant now) {
            queries.add(query);
            return new UserPage(List.of(), query.page(), query.size(), 0, Map.of());
        }

        @Override
        public Summary summary(Instant now, ZoneId zone, int months) {
            summaryZone = zone;
            summaryMonths = months;
            return new Summary(0, Map.of(), Map.of(), List.of());
        }

        @Override
        public List<SupportAccount> supportAccounts(Instant now) {
            return List.of();
        }
    }

    private static final class NoSubscriptions implements UserSubscriptionRepository {

        @Override
        public Optional<UserSubscription> findById(UUID subscriptionId) {
            return Optional.empty();
        }

        @Override
        public void save(UserSubscription subscription) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<UserSubscription> findByUserId(UUID userId) {
            return List.of();
        }
    }
}
