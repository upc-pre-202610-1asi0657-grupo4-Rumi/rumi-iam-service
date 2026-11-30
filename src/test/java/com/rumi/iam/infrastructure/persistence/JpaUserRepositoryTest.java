package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.PostgresTestContainer;
import com.rumi.iam.UserFixtures;
import com.rumi.iam.application.EmailAlreadyRegisteredException;
import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.model.UserStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({PostgresTestContainer.class, JpaUserRepository.class})
class JpaUserRepositoryTest {

    @Autowired
    private JpaUserRepository repository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void savesAndFindsAUserById() {
        repository.save(UserFixtures.administrator());

        assertThat(repository.findById(UserFixtures.USER_ID)).hasValueSatisfying(found -> {
            assertThat(found.getEmail()).isEqualTo(new EmailAddress(UserFixtures.EMAIL));
            assertThat(found.getFullName()).isEqualTo(UserFixtures.FULL_NAME);
            assertThat(found.getPasswordHash()).isEqualTo(UserFixtures.PASSWORD_HASH);
            assertThat(found.getRole()).isEqualTo(Role.ADMINISTRATOR);
            assertThat(found.getBuildingIds()).isEmpty();
            assertThat(found.getCreatedAt()).isEqualTo(UserFixtures.CREATED_AT);
        });
    }

    @Test
    void findsAUserByEmail() {
        repository.save(UserFixtures.administrator());

        assertThat(repository.findByEmail(new EmailAddress("ANA.TORRES@rumi.pe")))
                .hasValueSatisfying(found -> assertThat(found.getId()).isEqualTo(UserFixtures.USER_ID));
        assertThat(repository.existsByEmail(new EmailAddress(UserFixtures.EMAIL))).isTrue();
    }

    @Test
    void findsNothingForAnUnknownIdOrEmail() {
        assertThat(repository.findById(UUID.randomUUID())).isEmpty();
        assertThat(repository.findByEmail(new EmailAddress("nobody@rumi.pe"))).isEmpty();
        assertThat(repository.existsByEmail(new EmailAddress("nobody@rumi.pe"))).isFalse();
    }

    @Test
    void keepsTheBuildingIdsOfAUser() {
        Set<UUID> buildingIds = Set.of(
                UUID.fromString("3f2c8a10-6b7d-4e9f-a1b2-c3d4e5f60718"),
                UUID.fromString("9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d"));
        User resident = new User(UUID.randomUUID(), new EmailAddress("luis@rumi.pe"), "Luis Quispe",
                UserFixtures.PASSWORD_HASH, Role.RESIDENT, buildingIds, UserFixtures.CREATED_AT);

        repository.save(resident);

        assertThat(repository.findById(resident.getId())).hasValueSatisfying(found -> {
            assertThat(found.getRole()).isEqualTo(Role.RESIDENT);
            assertThat(found.getBuildingIds()).containsExactlyInAnyOrderElementsOf(buildingIds);
        });
    }

    @Test
    void rejectsASecondUserWithTheSameEmail() {
        repository.save(UserFixtures.administrator());
        User sameEmail = User.registerAdministrator(UUID.randomUUID(), new EmailAddress(UserFixtures.EMAIL),
                "Someone Else", UserFixtures.PASSWORD_HASH, UserFixtures.CREATED_AT);

        assertThatThrownBy(() -> repository.save(sameEmail)).isInstanceOf(EmailAlreadyRegisteredException.class);
    }

    @Test
    void keepsTheAccountOfAUserAndFindsWhatTheGatewayAndTheExpiryJobNeed() {
        Instant expiresAt = UserFixtures.CREATED_AT.plusSeconds(3600);
        User support = repository.save(User.registerPlatformSupport(UUID.randomUUID(),
                new EmailAddress("soporte@rumi.pe"), "Soporte Rumi", UserFixtures.PASSWORD_HASH, expiresAt,
                UserFixtures.CREATED_AT));
        User admin = repository.save(User.registerPlatformAdmin(UUID.randomUUID(), new EmailAddress("admin@rumi.pe"),
                "Admin Rumi", UserFixtures.PASSWORD_HASH, 1, UserFixtures.CREATED_AT));
        User suspended = repository.save(UserFixtures.administrator().signedInAt(UserFixtures.CREATED_AT).suspend());

        User found = repository.findById(suspended.getId()).orElseThrow();
        assertThat(found.getAccount().status()).isEqualTo(UserStatus.SUSPENDED);
        assertThat(found.getAccount().tokenVersion()).isEqualTo(1);
        assertThat(found.getAccount().lastLoginAt()).isEqualTo(UserFixtures.CREATED_AT);
        assertThat(repository.usedPlatformAdminSlots()).containsExactly(1);
        assertThat(repository.findWithRevokedTokens()).extracting(User::getId).containsExactly(suspended.getId());
        assertThat(repository.findSupportAccountsToExpire(expiresAt)).extracting(User::getId)
                .containsExactly(support.getId());
        assertThat(repository.findSupportAccountsToExpire(expiresAt.minusSeconds(1))).isEmpty();
        assertThat(admin.getAccount().accessExpiresAt()).isNull();
    }

    @Test
    void theDatabaseHasOnlySlotsOneAndTwo() {
        assertThatThrownBy(() -> insertPlatformAdmin("three@rumi.pe", 3))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseGivesASlotToOnePlatformAdministratorOnly() {
        repository.save(User.registerPlatformAdmin(UUID.randomUUID(), new EmailAddress("one@rumi.pe"), "Admin Uno",
                UserFixtures.PASSWORD_HASH, 1, UserFixtures.CREATED_AT));

        assertThatThrownBy(() -> insertPlatformAdmin("again@rumi.pe", 1))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesASupportAccountWithoutExpiry() {
        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO users (id, email, full_name, password_hash, role, "
                + "created_at) VALUES (?, 'support@rumi.pe', 'Sin Fecha', 'x', 'PLATFORM_SUPPORT', now())",
                UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class);
    }

    private void insertPlatformAdmin(String email, int slot) {
        jdbcTemplate.update("INSERT INTO users (id, email, full_name, password_hash, role, created_at, "
                + "platform_admin_slot) VALUES (?, ?, 'Admin', 'x', 'PLATFORM_ADMIN', now(), ?)", UUID.randomUUID(),
                email, slot);
    }
}
