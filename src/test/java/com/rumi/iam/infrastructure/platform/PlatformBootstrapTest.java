package com.rumi.iam.infrastructure.platform;

import com.rumi.iam.application.UserProfilePublisher;
import com.rumi.iam.application.RecordingIamEventOutbox;
import com.rumi.iam.UserFixtures;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.repository.UserRepository;
import com.rumi.iam.domain.service.PasswordHasher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(OutputCaptureExtension.class)
class PlatformBootstrapTest {

    private static final String PASSWORD = "Admin-Rumi-Only-For-Tests-2026";
    private static final Instant NOW = UserFixtures.CREATED_AT;

    private final Users users = new Users();
    private final List<AuditEntry> audit = new ArrayList<>();
    private final RecordingIamEventOutbox outbox = new RecordingIamEventOutbox();
    private final PasswordHasher hasher = new PasswordHasher() {
        @Override
        public String hash(String rawPassword) {
            return "hashed:" + rawPassword.length();
        }

        @Override
        public boolean matches(String rawPassword, String hash) {
            return false;
        }
    };

    @Test
    void createsTheAdminInTheFirstFreeSlotOnceAndNeverLogsThePassword(CapturedOutput output) {
        bootstrap(true, "admin@rumi.pe", PASSWORD, null, null).run(null);
        bootstrap(true, "admin@rumi.pe", PASSWORD, null, null).run(null);

        assertThat(users.all()).singleElement().satisfies(admin -> {
            assertThat(admin.getRole()).isEqualTo(Role.PLATFORM_ADMIN);
            assertThat(admin.getAccount().platformAdminSlot()).isEqualTo(1);
            assertThat(admin.getPasswordHash()).doesNotContain(PASSWORD);
        });
        assertThat(audit).extracting(AuditEntry::type).containsExactly("PLATFORM_ADMIN_BOOTSTRAPPED");
        assertThat(outbox.profiles).singleElement()
                .satisfies(event -> assertThat(event.role()).isEqualTo("PLATFORM_ADMIN"));
        assertThat(output.getAll()).doesNotContain(PASSWORD).doesNotContain("admin@rumi.pe").contains("a***@rumi.pe");
    }

    @Test
    void neverCreatesAThirdPlatformAdministrator(CapturedOutput output) {
        bootstrap(true, "first@rumi.pe", PASSWORD, null, null).run(null);
        bootstrap(true, "second@rumi.pe", PASSWORD, null, null).run(null);
        bootstrap(true, "third@rumi.pe", PASSWORD, null, null).run(null);

        assertThat(users.all()).extracting(user -> user.getAccount().platformAdminSlot()).containsExactly(1, 2);
        assertThat(output.getOut()).contains("both platform administrator slots are taken");
    }

    @Test
    void createsNothingWhenOffAndRefusesAWeakPassword() {
        bootstrap(false, "admin@rumi.pe", PASSWORD, null, null).run(null);
        assertThat(users.all()).isEmpty();

        PlatformBootstrap weak = bootstrap(true, "admin@rumi.pe", "short", null, null);
        assertThatThrownBy(() -> weak.run(null)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PLATFORM_ADMIN_PASSWORD").hasMessageNotContaining("short");
    }

    @Test
    void theDevSupportAccountExpiresAfterTheMaximumAccess() {
        bootstrap(true, null, null, "soporte@rumi.pe", PASSWORD).run(null);

        assertThat(users.all()).singleElement().satisfies(support -> {
            assertThat(support.getRole()).isEqualTo(Role.PLATFORM_SUPPORT);
            assertThat(support.getAccount().accessExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(90)));
        });
    }

    private PlatformBootstrap bootstrap(boolean enabled, String adminEmail, String adminPassword, String supportEmail,
                                        String supportPassword) {
        return new PlatformBootstrap(new PlatformBootstrapProperties(enabled, adminEmail, adminPassword, "Admin Rumi",
                supportEmail, supportPassword, "Soporte Rumi"), users, audit::add, new UserProfilePublisher(outbox),
                hasher, Duration.ofDays(90),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static final class Users implements UserRepository {

        private final Map<UUID, User> byId = new LinkedHashMap<>();

        List<User> all() {
            return List.copyOf(byId.values());
        }

        @Override
        public Optional<User> findById(UUID id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public Optional<User> findByEmail(EmailAddress email) {
            return byId.values().stream().filter(user -> user.getEmail().equals(email)).findFirst();
        }

        @Override
        public boolean existsByEmail(EmailAddress email) {
            return findByEmail(email).isPresent();
        }

        @Override
        public User save(User user) {
            byId.put(user.getId(), user);
            return user;
        }

        @Override
        public Set<Integer> usedPlatformAdminSlots() {
            return byId.values().stream().map(user -> user.getAccount().platformAdminSlot())
                    .filter(Objects::nonNull).collect(Collectors.toSet());
        }

        @Override
        public List<User> findSupportAccountsToExpire(Instant now) {
            return List.of();
        }

        @Override
        public List<User> findWithRevokedTokens() {
            return List.of();
        }
    }
}
