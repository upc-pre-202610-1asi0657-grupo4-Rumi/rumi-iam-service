package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.PostgresTestContainer;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.repository.PlatformUserDirectory;
import com.rumi.iam.domain.repository.PlatformUserDirectory.Sort;
import com.rumi.iam.domain.repository.PlatformUserDirectory.UserQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The platform list of users on PostgreSQL (docs/schema.sql).
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({PostgresTestContainer.class, JdbcPlatformUserDirectory.class})
class JdbcPlatformUserDirectoryTest {

    private static final Instant NOW = Instant.parse("2026-11-29T15:00:00Z");
    private static final UUID ANA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID LUIS = UUID.fromString("a0000000-0000-4000-8000-000000000002");
    private static final UUID RITA = UUID.fromString("a0000000-0000-4000-8000-000000000003");
    private static final UUID SOPORTE = UUID.fromString("a0000000-0000-4000-8000-000000000004");

    @Autowired
    private JdbcPlatformUserDirectory directory;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void users() {
        for (String table : List.of("user_subscriptions", "user_building_ids", "device_tokens", "password_reset_tokens",
                "user_alert_phones", "users")) {
            jdbc.update("DELETE FROM " + table);
        }
        insert(ANA, "ana.torres@rumi.pe", "Ana Torres", "ADMINISTRATOR", "ACTIVE", "2026-11-01 04:59:00", null);
        insert(LUIS, "luis.quispe@rumi.pe", "Luis Quispe", "RESIDENT", "SUSPENDED", "2026-06-10 12:00:00", null);
        insert(RITA, "rita.salas@rumi.pe", "Rita Salas", "ADMINISTRATOR", "ACTIVE", "2025-11-30 12:00:00", null);
        insert(SOPORTE, "soporte@rumi.pe", "Soporte Rumi", "PLATFORM_SUPPORT", "ACTIVE", "2026-10-01 12:00:00",
                "2026-11-20 00:00:00");
        jdbc.update("UPDATE users SET last_login_at = '2026-11-28 10:00:00' WHERE id = ?", RITA);
        subscription(RITA, "ACTIVE", "2026-12-20 00:00:00");
        subscription(ANA, "ACTIVE", "2026-11-01 00:00:00");
    }

    @Test
    void filtersByTextRoleStatusAndSubscription() {
        assertThat(ids(query("TORRES", null, null, null))).containsExactly(ANA);
        assertThat(ids(query("rumi.pe", Role.ADMINISTRATOR, null, null))).containsExactly(ANA, RITA);
        assertThat(ids(query(null, null, UserStatus.SUSPENDED, null))).containsExactly(LUIS);
        assertThat(ids(query(null, null, null, true))).as("an expired subscription is not active").containsExactly(RITA);
        assertThat(ids(query(null, null, null, false))).containsExactly(ANA, SOPORTE, LUIS);
        assertThat(ids(query("100%_", null, null, null))).as("% and _ are matched literally").isEmpty();
    }

    @Test
    void aSupportAccountPastItsDateIsExpired() {
        assertThat(directory.search(query(null, Role.PLATFORM_SUPPORT, null, null), NOW).items())
                .singleElement().satisfies(row -> assertThat(row.status()).isEqualTo(UserStatus.EXPIRED));
        assertThat(ids(query(null, null, UserStatus.EXPIRED, null))).containsExactly(SOPORTE);
        assertThat(directory.supportAccounts(NOW)).singleElement()
                .satisfies(account -> assertThat(account.status()).isEqualTo(UserStatus.EXPIRED));
    }

    @Test
    void ordersBySubscriptionOrLastSignInAndPages() {
        PlatformUserDirectory.UserPage bySubscription = directory.search(
                new UserQuery(null, null, null, null, Sort.SUBSCRIPTION, false, 0, 20), NOW);
        assertThat(bySubscription.items().getFirst().id()).isEqualTo(RITA);
        assertThat(bySubscription.items().getFirst().subscription().active()).isTrue();
        assertThat(bySubscription.items().getFirst().subscription().planCode()).isEqualTo("MONTHLY");
        assertThat(directory.search(new UserQuery(null, null, null, null, Sort.LAST_LOGIN_AT, false, 0, 1), NOW)
                .items()).extracting(PlatformUserDirectory.UserRow::id).containsExactly(RITA);
        PlatformUserDirectory.UserPage second = directory.search(
                new UserQuery(null, null, null, null, Sort.CREATED_AT, true, 1, 2), NOW);
        assertThat(second.totalElements()).isEqualTo(4);
        assertThat(second.items()).extracting(PlatformUserDirectory.UserRow::id).containsExactly(SOPORTE, ANA);
    }

    @Test
    void theTotalsByRoleIgnoreTheRoleFilter() {
        assertThat(directory.search(query(null, Role.RESIDENT, null, null), NOW).totalsByRole())
                .containsEntry(Role.ADMINISTRATOR, 2L).containsEntry(Role.RESIDENT, 1L)
                .containsEntry(Role.PLATFORM_SUPPORT, 1L);
    }

    @Test
    void theSummaryCountsTwelveMonthsOfSignUpsInLimaTime() {
        PlatformUserDirectory.Summary summary = directory.summary(NOW, ZoneId.of("America/Lima"), 12);

        assertThat(summary.total()).isEqualTo(4);
        assertThat(summary.byStatus()).containsEntry(UserStatus.ACTIVE, 2L).containsEntry(UserStatus.SUSPENDED, 1L)
                .containsEntry(UserStatus.EXPIRED, 1L);
        assertThat(summary.signupsByMonth()).hasSize(12);
        assertThat(summary.signupsByMonth().getFirst().month()).isEqualTo(YearMonth.of(2025, 12));
        assertThat(summary.signupsByMonth().getLast().month()).isEqualTo(YearMonth.of(2026, 11));
        // Ana signed up on 2026-11-01 04:59 UTC, which is still October 31 in Lima; Rita, in November 2025 (outside).
        assertThat(summary.signupsByMonth()).filteredOn(month -> month.count() > 0)
                .extracting(month -> month.month() + " " + month.count())
                .containsExactly("2026-06 1", "2026-10 1");
    }

    private UserQuery query(String text, Role role, UserStatus status, Boolean subscribed) {
        return new UserQuery(text, role, status, subscribed, Sort.CREATED_AT, false, 0, 20);
    }

    private List<UUID> ids(UserQuery query) {
        return directory.search(query, NOW).items().stream().map(PlatformUserDirectory.UserRow::id).toList();
    }

    private void insert(UUID id, String email, String name, String role, String status, String createdAt,
                        String accessExpiresAt) {
        jdbc.update("INSERT INTO users (id, email, full_name, password_hash, role, created_at, status, token_version,"
                        + " access_expires_at) VALUES (?, ?, ?, 'hash', ?, ?::timestamp, ?, 0, ?::timestamp)",
                id, email, name, role, createdAt, status, accessExpiresAt);
    }

    private void subscription(UUID userId, String status, String expiresAt) {
        jdbc.update("INSERT INTO user_subscriptions (subscription_id, user_id, building_id, plan_code, status,"
                        + " starts_at, expires_at, updated_at) VALUES (?, ?, ?, 'MONTHLY', ?, now(), ?::timestamp, now())",
                UUID.randomUUID(), userId, UUID.randomUUID(), status, expiresAt);
    }
}
