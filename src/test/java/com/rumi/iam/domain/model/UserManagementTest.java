package com.rumi.iam.domain.model;

import com.rumi.iam.UserFixtures;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The rules of the accounts the staff of Rumi manages (T10c).
 */
class UserManagementTest {

    private static final Instant NOW = UserFixtures.CREATED_AT;
    private static final EmailAddress EMAIL = new EmailAddress("carla.rojas@rumi.pe");

    @Test
    void anInvitedUserCannotSignInUntilItIsActivated() {
        User invited = User.invite(UUID.randomUUID(), EMAIL, "Carla Rojas", Role.ADMINISTRATOR, "hash", NOW);

        assertThat(invited.statusAt(NOW)).isEqualTo(UserStatus.PENDING_ACTIVATION);
        assertThat(invited.activate().isActiveAt(NOW)).isTrue();
        assertThatThrownBy(() -> invited.activate().activate()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> User.invite(UUID.randomUUID(), EMAIL, "Carla", Role.PLATFORM_ADMIN, "hash", NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anInvitedSupportAccountHasAnAccessDateInTheFuture() {
        User support = User.inviteSupport(UUID.randomUUID(), EMAIL, "Lucia Paredes", "hash",
                NOW.plus(Duration.ofDays(30)), NOW);

        assertThat(support.getRole()).isEqualTo(Role.PLATFORM_SUPPORT);
        assertThat(support.statusAt(NOW)).isEqualTo(UserStatus.PENDING_ACTIVATION);
        assertThatThrownBy(() -> User.inviteSupport(UUID.randomUUID(), EMAIL, "Lucia", "hash", NOW, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theRoleChangesOnlyBetweenAdministratorAndResidentWithoutBuildings() {
        User administrator = UserFixtures.administrator();

        User resident = administrator.changeRole(Role.RESIDENT);

        assertThat(resident.getRole()).isEqualTo(Role.RESIDENT);
        assertThat(resident.getAccount().tokenVersion()).isEqualTo(administrator.getAccount().tokenVersion() + 1);
        assertThatThrownBy(() -> administrator.changeRole(Role.ADMINISTRATOR)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> administrator.changeRole(Role.PLATFORM_SUPPORT))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> administrator.linkBuilding(UUID.randomUUID()).changeRole(Role.RESIDENT))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anonymizingKeepsOnlyTheUuid() {
        User resident = new User(UUID.randomUUID(), EMAIL, "Luis Quispe", "hash", Role.RESIDENT,
                Set.of(UUID.randomUUID()), NOW);

        User anonymized = resident.anonymize("other-hash");

        assertThat(anonymized.getId()).isEqualTo(resident.getId());
        assertThat(anonymized.getEmail().value()).isEqualTo("deleted+" + resident.getId() + "@anon.rumi.invalid");
        assertThat(anonymized.getFullName()).isEqualTo("Usuario eliminado");
        assertThat(anonymized.getPasswordHash()).isEqualTo("other-hash");
        assertThat(anonymized.getBuildingIds()).isEmpty();
        assertThat(anonymized.getAccount().status()).isEqualTo(UserStatus.DELETED);
        assertThat(anonymized.getAccount().tokenVersion()).isEqualTo(1);
        assertThatThrownBy(() -> anonymized.anonymize("hash")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> anonymized.rename("Otro")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theStaffIsNotAnonymized() {
        User admin = User.registerPlatformAdmin(UUID.randomUUID(), EMAIL, "Admin", "hash", 1, NOW);

        assertThatThrownBy(() -> admin.anonymize("hash")).isInstanceOf(IllegalStateException.class);
    }
}
