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
 * The account of a user (T10a): who may sign in, the token version that revokes the tokens already issued, and the
 * rules of the two platform roles.
 */
class UserAccountTest {

    private static final Instant NOW = UserFixtures.CREATED_AT;
    private static final EmailAddress EMAIL = new EmailAddress("admin@rumi.pe");

    @Test
    void aUserStartsActiveWithTokenVersionZero() {
        User user = UserFixtures.administrator();

        assertThat(user.getAccount()).isEqualTo(AccountState.active());
        assertThat(user.isActiveAt(NOW)).isTrue();
    }

    @Test
    void aPlatformAdministratorTakesSlotOneOrTwoAndBelongsToNoBuilding() {
        User admin = User.registerPlatformAdmin(UUID.randomUUID(), EMAIL, "Admin Rumi", UserFixtures.PASSWORD_HASH,
                2, NOW);

        assertThat(admin.getRole()).isEqualTo(Role.PLATFORM_ADMIN);
        assertThat(admin.getAccount().platformAdminSlot()).isEqualTo(2);
        assertThat(admin.getBuildingIds()).isEmpty();
        assertThatThrownBy(() -> User.registerPlatformAdmin(UUID.randomUUID(), EMAIL, "Admin Rumi",
                UserFixtures.PASSWORD_HASH, 3, NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new User(UUID.randomUUID(), EMAIL, "Admin Rumi", UserFixtures.PASSWORD_HASH,
                Role.PLATFORM_ADMIN, Set.of(), NOW)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("slot");
        assertThatThrownBy(() -> new User(UUID.randomUUID(), EMAIL, "Admin Rumi", UserFixtures.PASSWORD_HASH,
                Role.PLATFORM_ADMIN, Set.of(UUID.randomUUID()), NOW,
                new AccountState(UserStatus.ACTIVE, 0, null, null, 1))).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The staff of Rumi belongs to no building");
    }

    @Test
    void aSupportAccountNeedsAnExpiryInTheFutureAndExpiresThen() {
        Instant expiresAt = NOW.plus(Duration.ofDays(90));
        User support = User.registerPlatformSupport(UUID.randomUUID(), EMAIL, "Soporte Rumi",
                UserFixtures.PASSWORD_HASH, expiresAt, NOW);

        assertThat(support.isActiveAt(expiresAt.minusSeconds(1))).isTrue();
        assertThat(support.statusAt(expiresAt)).isEqualTo(UserStatus.EXPIRED);
        assertThatThrownBy(() -> User.registerPlatformSupport(UUID.randomUUID(), EMAIL, "Soporte Rumi",
                UserFixtures.PASSWORD_HASH, NOW, NOW)).isInstanceOf(IllegalArgumentException.class);

        User expired = support.expire();
        assertThat(expired.getAccount().status()).isEqualTo(UserStatus.EXPIRED);
        assertThat(expired.getAccount().tokenVersion()).isEqualTo(1);
    }

    @Test
    void revokingOrSuspendingRaisesTheTokenVersionAndReactivatingKeepsIt() {
        User user = UserFixtures.administrator();

        User revoked = user.revokeSessions();
        assertThat(revoked.getAccount().tokenVersion()).isEqualTo(1);
        assertThat(revoked.isActiveAt(NOW)).isTrue();

        User suspended = revoked.suspend();
        assertThat(suspended.getAccount().status()).isEqualTo(UserStatus.SUSPENDED);
        assertThat(suspended.getAccount().tokenVersion()).isEqualTo(2);
        assertThat(suspended.isActiveAt(NOW)).isFalse();
        assertThatThrownBy(suspended::suspend).isInstanceOf(IllegalStateException.class);

        User reactivated = suspended.reactivate();
        assertThat(reactivated.isActiveAt(NOW)).isTrue();
        assertThat(reactivated.getAccount().tokenVersion()).isEqualTo(2);
        assertThatThrownBy(reactivated::reactivate).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aSignInRecordsWhenItHappened() {
        assertThat(UserFixtures.administrator().signedInAt(NOW).getAccount().lastLoginAt()).isEqualTo(NOW);
    }
}
