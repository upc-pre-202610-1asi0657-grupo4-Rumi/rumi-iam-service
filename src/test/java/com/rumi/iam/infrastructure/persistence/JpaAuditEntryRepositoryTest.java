package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.PostgresTestContainer;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.repository.AuditTrail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * audit_entries on PostgreSQL (docs/schema.sql): idempotent writes, the filters of both views, the order, the paging,
 * the jsonb details and the retention.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@ImportAutoConfiguration(JacksonAutoConfiguration.class)
@Import({PostgresTestContainer.class, JpaAuditEntryRepository.class})
class JpaAuditEntryRepositoryTest {

    private static final Instant T0 = Instant.parse("2026-11-29T10:00:00Z");
    private static final UUID USER = UUID.fromString("c1d2e3f4-a5b6-4c7d-8e9f-0a1b2c3d4e5f");
    private static final UUID OTHER_USER = UUID.fromString("d4e5f6a7-b8c9-4d0e-9f1a-2b3c4d5e6f70");
    private static final UUID ADMIN = UUID.fromString("a1a1a1a1-0000-4000-8000-000000000001");

    @Autowired
    private JpaAuditEntryRepository repository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void startClean() {
        jdbcTemplate.update("DELETE FROM audit_entries");
    }

    @Test
    void anEntryWithAnEventIdAlreadyRecordedIsIgnored() {
        UUID eventId = UUID.randomUUID();
        repository.add(AuditEntry.fromEvent(eventId, "billing", "PAYMENT_RECORDED", USER, null, USER, T0,
                Map.of("amount", new BigDecimal("199.00"))));
        repository.add(AuditEntry.fromEvent(eventId, "billing", "PAYMENT_RECORDED", USER, null, USER, T0, Map.of()));

        assertThat(search(new AuditTrail.Query(USER, null, Set.of(), null, null, false, 0, 20)).items())
                .singleElement().satisfies(entry -> {
                    assertThat(entry.eventId()).isEqualTo(eventId);
                    assertThat(entry.details()).containsKey("amount");
                });
    }

    @Test
    void theTimelineOfAUserIsNewestFirstAndFilteredByTypeAndPeriod() {
        repository.add(AuditEntry.userAction(USER, Role.ADMINISTRATOR, "USER_REGISTERED", Map.of(), T0));
        repository.add(AuditEntry.userAction(USER, Role.ADMINISTRATOR, "USER_SIGNED_IN", Map.of(), T0.plusSeconds(60)));
        repository.add(AuditEntry.userAction(USER, Role.ADMINISTRATOR, "USER_SIGNED_IN", Map.of(), T0.plusSeconds(120)));
        repository.add(AuditEntry.userAction(OTHER_USER, Role.RESIDENT, "USER_SIGNED_IN", Map.of(), T0));

        assertThat(search(new AuditTrail.Query(USER, null, Set.of(), null, null, false, 0, 20)).items())
                .extracting(AuditEntry::occurredAt)
                .containsExactly(T0.plusSeconds(120), T0.plusSeconds(60), T0);
        assertThat(search(new AuditTrail.Query(USER, null, Set.of("USER_SIGNED_IN"), T0.plusSeconds(60),
                T0.plusSeconds(120), false, 0, 20)).items())
                .extracting(AuditEntry::occurredAt).containsExactly(T0.plusSeconds(60));
    }

    @Test
    void thePlatformViewHasOnlyPlatformActionsFilteredByActor() {
        repository.add(AuditEntry.iamAction(ADMIN, Role.PLATFORM_ADMIN, USER, "PLATFORM_USER_SUSPENDED",
                "Prueba de auditoria de plataforma", Map.of("statusAfter", "SUSPENDED"), T0));
        repository.add(AuditEntry.iamAction(null, null, OTHER_USER, "PLATFORM_SUPPORT_ACCESS_EXPIRED", null, Map.of(),
                T0.plusSeconds(10)));
        repository.add(AuditEntry.userAction(USER, Role.ADMINISTRATOR, "USER_SIGNED_IN", Map.of(), T0.plusSeconds(20)));

        assertThat(search(new AuditTrail.Query(null, null, Set.of(), null, null, true, 0, 20)).items())
                .extracting(AuditEntry::type)
                .containsExactly("PLATFORM_SUPPORT_ACCESS_EXPIRED", "PLATFORM_USER_SUSPENDED");
        assertThat(search(new AuditTrail.Query(null, ADMIN, Set.of(), null, null, true, 0, 20)).items())
                .singleElement().satisfies(entry -> {
                    assertThat(entry.actorRole()).isEqualTo(Role.PLATFORM_ADMIN);
                    assertThat(entry.reason()).isEqualTo("Prueba de auditoria de plataforma");
                    assertThat(entry.details()).containsEntry("statusAfter", "SUSPENDED");
                });
    }

    @Test
    void pagesCountEveryMatchingEntry() {
        for (int i = 0; i < 5; i++) {
            repository.add(AuditEntry.userAction(USER, Role.RESIDENT, "USER_SIGNED_IN", Map.of(), T0.plusSeconds(i)));
        }

        AuditTrail.Page second = search(new AuditTrail.Query(USER, null, Set.of(), null, null, false, 1, 2));

        assertThat(second.totalElements()).isEqualTo(5);
        assertThat(second.totalPages()).isEqualTo(3);
        assertThat(second.items()).extracting(AuditEntry::occurredAt)
                .containsExactly(T0.plusSeconds(2), T0.plusSeconds(1));
    }

    @Test
    void theRetentionDeletesOnlyOlderEntries() {
        repository.add(AuditEntry.userAction(USER, Role.RESIDENT, "USER_SIGNED_IN", Map.of(), T0));
        repository.add(AuditEntry.userAction(USER, Role.RESIDENT, "USER_SIGNED_IN", Map.of(), T0.plusSeconds(60)));

        assertThat(repository.deleteOccurredBefore(T0.plusSeconds(1))).isEqualTo(1);
        assertThat(search(new AuditTrail.Query(USER, null, Set.of(), null, null, false, 0, 20)).items())
                .extracting(AuditEntry::occurredAt).containsExactly(T0.plusSeconds(60));
    }

    private AuditTrail.Page search(AuditTrail.Query query) {
        return repository.search(query);
    }
}
