package com.rumi.iam.application;

import com.rumi.iam.MutableClock;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.UserSubscription;
import com.rumi.iam.domain.repository.AuditTrail;
import com.rumi.iam.domain.repository.UserSubscriptionRepository;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditTrailApplicationServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-29T15:00:00Z");
    private static final UUID OWNER = UUID.fromString("c1d2e3f4-a5b6-4c7d-8e9f-0a1b2c3d4e5f");
    private static final UUID BUILDING = UUID.fromString("7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d");
    private static final UUID SUBSCRIPTION = UUID.fromString("9e2f3a4b-5c6d-4e7f-8a9b-0c1d2e3f4a5b");
    private static final PlatformActor SUPPORT = new PlatformActor(UUID.randomUUID(), Role.PLATFORM_SUPPORT);

    private final List<AuditEntry> audit = new ArrayList<>();
    private final Map<UUID, UserSubscription> subscriptions = new HashMap<>();
    private final InMemoryProcessedEventRepository processedEvents = new InMemoryProcessedEventRepository();
    private final RecordingTrail trail = new RecordingTrail();
    private final AuditTrailApplicationService service = new AuditTrailApplicationService(audit::add, trail,
            new MapSubscriptions(subscriptions), processedEvents, Duration.ofDays(365), new MutableClock(NOW));

    @Test
    void aSubscriptionIsKeptAndRecordedInTheTimelineOfItsOwnerOnce() {
        UUID eventId = UUID.randomUUID();
        UserSubscription active = subscription("ACTIVE", NOW.minusSeconds(60));

        assertThat(service.applySubscriptionChanged(eventId, active)).isTrue();
        assertThat(service.applySubscriptionChanged(eventId, active)).isFalse();

        assertThat(subscriptions).containsEntry(SUBSCRIPTION, active);
        assertThat(audit).singleElement().satisfies(entry -> {
            assertThat(entry.eventId()).isEqualTo(eventId);
            assertThat(entry.type()).isEqualTo("SUBSCRIPTION_CHANGED");
            assertThat(entry.source()).isEqualTo("billing");
            assertThat(entry.subjectUserId()).isEqualTo(OWNER);
            assertThat(entry.subjectBuildingId()).isEqualTo(BUILDING);
            assertThat(entry.details()).containsEntry("planCode", "MONTHLY").containsEntry("status", "ACTIVE")
                    .containsKey("expiresAt");
        });
    }

    @Test
    void anOlderEventDoesNotOverwriteTheSubscriptionButIsStillRecorded() {
        service.applySubscriptionChanged(UUID.randomUUID(), subscription("ACTIVE", NOW));

        service.applySubscriptionChanged(UUID.randomUUID(), subscription("PENDING_PAYMENT", NOW.minusSeconds(60)));

        assertThat(subscriptions.get(SUBSCRIPTION).status()).isEqualTo("ACTIVE");
        assertThat(audit).hasSize(2);
    }

    @Test
    void theTimelineIsOfTheUserAndThePlatformViewOnlyOfPlatformActions() {
        UUID admin = UUID.randomUUID();

        service.timeline(SUPPORT, OWNER, Set.of("USER_SIGNED_IN"), null, null, 0, 20);
        service.platformActions(SUPPORT, admin, OWNER, Set.of(), NOW.minusSeconds(3600), NOW, 2, 50);

        assertThat(trail.queries).containsExactly(
                new AuditTrail.Query(OWNER, null, Set.of("USER_SIGNED_IN"), null, null, false, 0, 20),
                new AuditTrail.Query(OWNER, admin, Set.of(), NOW.minusSeconds(3600), NOW, true, 2, 50));
    }

    @Test
    void refusesAnInvalidPageSizePeriodOrType() {
        assertThatThrownBy(() -> service.timeline(SUPPORT, OWNER, null, null, null, -1, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.timeline(SUPPORT, OWNER, null, null, null, 0, 101))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.timeline(SUPPORT, OWNER, null, NOW, NOW, 0, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.platformActions(SUPPORT, null, null, Set.of("drop table"), null, null, 0, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(trail.queries).isEmpty();
    }

    @Test
    void withoutAPlatformActorNothingIsRead() {
        assertThatThrownBy(() -> service.timeline(null, OWNER, null, null, null, 0, 20))
                .isInstanceOf(PlatformAccessDeniedException.class);
    }

    @Test
    void theRetentionDeletesWhatIsOlderThan365Days() {
        service.deleteExpiredEntries();

        assertThat(trail.deletedBefore).containsExactly(NOW.minus(Duration.ofDays(365)));
    }

    private static UserSubscription subscription(String status, Instant updatedAt) {
        Instant expiresAt = "ACTIVE".equals(status) ? NOW.plus(Duration.ofDays(30)) : null;
        return new UserSubscription(SUBSCRIPTION, OWNER, BUILDING, "MONTHLY", status, expiresAt == null ? null : NOW,
                expiresAt, updatedAt);
    }

    private static final class RecordingTrail implements AuditTrail {

        final List<Query> queries = new ArrayList<>();
        final List<Instant> deletedBefore = new ArrayList<>();

        @Override
        public Page search(Query query) {
            queries.add(query);
            return new Page(List.of(), query.page(), query.size(), 0);
        }

        @Override
        public int deleteOccurredBefore(Instant before) {
            deletedBefore.add(before);
            return 0;
        }
    }

    private record MapSubscriptions(Map<UUID, UserSubscription> map) implements UserSubscriptionRepository {

        @Override
        public Optional<UserSubscription> findById(UUID subscriptionId) {
            return Optional.ofNullable(map.get(subscriptionId));
        }

        @Override
        public void save(UserSubscription subscription) {
            map.put(subscription.subscriptionId(), subscription);
        }

        @Override
        public List<UserSubscription> findByUserId(UUID userId) {
            return map.values().stream().filter(subscription -> subscription.userId().equals(userId)).toList();
        }
    }
}
