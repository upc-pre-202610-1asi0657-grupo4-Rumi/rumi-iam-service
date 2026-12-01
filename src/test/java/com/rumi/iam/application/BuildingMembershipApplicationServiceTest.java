package com.rumi.iam.application;

import java.util.List;
import java.util.ArrayList;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.UserFixtures;
import com.rumi.iam.domain.event.AlertContactChanged;
import com.rumi.iam.domain.model.DevicePlatform;
import com.rumi.iam.domain.model.DeviceToken;
import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BuildingMembershipApplicationServiceTest {

    private static final UUID BUILDING_ID = UUID.fromString("7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d");
    private static final UUID OTHER_BUILDING_ID = UUID.fromString("1f2e3d4c-5b6a-4978-8695-a4b3c2d1e0f9");

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private static final Instant NOW = Instant.parse("2026-11-28T06:00:00Z");

    private final InMemoryProcessedEventRepository processedEvents = new InMemoryProcessedEventRepository();
    private final RecordingIamEventOutbox outbox = new RecordingIamEventOutbox();
    private final InMemoryDeviceTokenRepository deviceTokens = new InMemoryDeviceTokenRepository();
    private final List<AuditEntry> audit = new ArrayList<>();
    private final BuildingMembershipApplicationService service = new BuildingMembershipApplicationService(
            users, processedEvents, new AlertContactPublisher(deviceTokens, new InMemoryAlertPhoneRepository(), outbox),
            audit::add, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void linksTheAdministratorToTheBuildingItRegistered() {
        users.save(UserFixtures.administrator());
        UUID eventId = UUID.randomUUID();

        assertThat(service.linkAdministrator(eventId, BUILDING_ID, UserFixtures.USER_ID, NOW)).isTrue();

        assertThat(users.findById(UserFixtures.USER_ID).orElseThrow().getBuildingIds()).containsExactly(BUILDING_ID);
        assertThat(processedEvents.processed).containsEntry(eventId, "BuildingRegistered");
        assertThat(audit).singleElement().satisfies(entry -> {
            assertThat(entry.eventId()).isEqualTo(eventId);
            assertThat(entry.type()).isEqualTo("BUILDING_REGISTERED");
            assertThat(entry.source()).isEqualTo("building");
            assertThat(entry.subjectUserId()).isEqualTo(UserFixtures.USER_ID);
            assertThat(entry.subjectBuildingId()).isEqualTo(BUILDING_ID);
        });
    }

    @Test
    void aLinkThatAlreadyExistedIsNotAuditedAgain() {
        users.save(UserFixtures.administrator().linkBuilding(BUILDING_ID));

        assertThat(service.linkAdministrator(UUID.randomUUID(), BUILDING_ID, UserFixtures.USER_ID, NOW)).isTrue();

        assertThat(audit).isEmpty();
    }

    @Test
    void aNewLinkStoresTheAlertContactWithAllTheBuildingsOfTheUser() {
        users.save(UserFixtures.administrator().linkBuilding(OTHER_BUILDING_ID));

        service.linkAdministrator(UUID.randomUUID(), BUILDING_ID, UserFixtures.USER_ID, NOW);

        assertThat(outbox.events).singleElement().satisfies(event -> {
            assertThat(event.userId()).isEqualTo(UserFixtures.USER_ID);
            assertThat(event.buildingIds()).containsExactlyInAnyOrder(BUILDING_ID, OTHER_BUILDING_ID);
            assertThat(event.email()).isEqualTo(UserFixtures.EMAIL);
            assertThat(event.occurredAt()).isEqualTo(NOW);
            assertThat(event.eventId()).isNotNull();
        });
    }

    @Test
    void theAlertContactCarriesTheDevicesTheUserAlreadyRegistered() {
        users.save(UserFixtures.administrator());
        deviceTokens.save(DeviceToken.register(UUID.randomUUID(), UserFixtures.USER_ID, "fcm-token-of-the-phone",
                DevicePlatform.ANDROID, NOW));

        service.linkAdministrator(UUID.randomUUID(), BUILDING_ID, UserFixtures.USER_ID, NOW);

        assertThat(outbox.events).singleElement().satisfies(event -> assertThat(event.devices())
                .extracting(AlertContactChanged.Device::token).containsExactly("fcm-token-of-the-phone"));
    }

    @Test
    void aResidentWhoJoinsGetsItsAlertContactStoredToo() {
        UUID residentId = UUID.randomUUID();
        users.save(resident(residentId));

        service.linkResident(UUID.randomUUID(), BUILDING_ID, residentId, NOW);

        assertThat(outbox.events).singleElement().satisfies(event -> {
            assertThat(event.userId()).isEqualTo(residentId);
            assertThat(event.buildingIds()).containsExactly(BUILDING_ID);
            assertThat(event.email()).isEqualTo("luis." + residentId + "@rumi.pe");
        });
    }

    @Test
    void anEventDeliveredAgainIsDiscardedByItsEventId() {
        users.save(UserFixtures.administrator());
        UUID eventId = UUID.randomUUID();
        service.linkAdministrator(eventId, BUILDING_ID, UserFixtures.USER_ID, NOW);

        // Same eventId: discarded, whatever the payload says.
        assertThat(service.linkAdministrator(eventId, OTHER_BUILDING_ID, UserFixtures.USER_ID, NOW)).isFalse();

        assertThat(users.findById(UserFixtures.USER_ID).orElseThrow().getBuildingIds()).containsExactly(BUILDING_ID);
        assertThat(processedEvents.processed).hasSize(1);
        assertThat(outbox.events).hasSize(1);
    }

    @Test
    void aSecondEventForABuildingAlreadyLinkedChangesNothing() {
        users.save(UserFixtures.administrator().linkBuilding(BUILDING_ID));

        assertThat(service.linkAdministrator(UUID.randomUUID(), BUILDING_ID, UserFixtures.USER_ID, NOW)).isTrue();

        assertThat(users.findById(UserFixtures.USER_ID).orElseThrow().getBuildingIds()).containsExactly(BUILDING_ID);
        assertThat(outbox.events).as("nothing changed, so nothing to publish").isEmpty();
    }

    @Test
    void anUnknownUserIsRejectedAndTheEventIsNotMarkedAsProcessed() {
        UUID eventId = UUID.randomUUID();

        assertThatThrownBy(() -> service.linkAdministrator(eventId, BUILDING_ID, UserFixtures.USER_ID, NOW))
                .isInstanceOf(MembershipRejectedException.class)
                .hasMessage("User " + UserFixtures.USER_ID + " does not exist");
        assertThat(processedEvents.processed).isEmpty();
        assertThat(outbox.events).isEmpty();
    }

    @Test
    void linksTheResidentWhoAcceptedAnInvitation() {
        UUID residentId = UUID.randomUUID();
        users.save(resident(residentId));
        UUID eventId = UUID.randomUUID();

        assertThat(service.linkResident(eventId, BUILDING_ID, residentId, NOW)).isTrue();

        assertThat(users.findById(residentId).orElseThrow().getBuildingIds()).containsExactly(BUILDING_ID);
        assertThat(processedEvents.processed).containsEntry(eventId, "ResidentJoinedBuilding");
    }

    @Test
    void aResidentJoinedEventDeliveredAgainIsDiscarded() {
        UUID residentId = UUID.randomUUID();
        users.save(resident(residentId));
        UUID eventId = UUID.randomUUID();
        service.linkResident(eventId, BUILDING_ID, residentId, NOW);

        assertThat(service.linkResident(eventId, OTHER_BUILDING_ID, residentId, NOW)).isFalse();

        assertThat(users.findById(residentId).orElseThrow().getBuildingIds()).containsExactly(BUILDING_ID);
        assertThat(processedEvents.processed).hasSize(1);
    }

    @Test
    void anAdministratorCannotJoinABuildingAsAResident() {
        users.save(UserFixtures.administrator());

        assertThatThrownBy(() -> service.linkResident(UUID.randomUUID(), BUILDING_ID, UserFixtures.USER_ID, NOW))
                .isInstanceOf(MembershipRejectedException.class)
                .hasMessage("User " + UserFixtures.USER_ID + " is not a resident");
        assertThat(users.findById(UserFixtures.USER_ID).orElseThrow().getBuildingIds()).isEmpty();
        assertThat(processedEvents.processed).isEmpty();
    }

    @Test
    void anUnknownResidentIsRejected() {
        UUID residentId = UUID.randomUUID();

        assertThatThrownBy(() -> service.linkResident(UUID.randomUUID(), BUILDING_ID, residentId, NOW))
                .isInstanceOf(MembershipRejectedException.class)
                .hasMessage("User " + residentId + " does not exist");
    }

    private static User resident(UUID id) {
        return User.registerResident(id, new EmailAddress("luis." + id + "@rumi.pe"), "Luis Quispe",
                UserFixtures.PASSWORD_HASH, UserFixtures.CREATED_AT);
    }

    @Test
    void aResidentCannotBeLinkedAsTheAdministratorOfABuilding() {
        UUID residentId = UUID.randomUUID();
        users.save(new User(residentId, new EmailAddress("luis@rumi.pe"), "Luis Quispe", UserFixtures.PASSWORD_HASH,
                Role.RESIDENT, Set.of(), UserFixtures.CREATED_AT));

        assertThatThrownBy(() -> service.linkAdministrator(UUID.randomUUID(), BUILDING_ID, residentId, NOW))
                .isInstanceOf(MembershipRejectedException.class)
                .hasMessage("User " + residentId + " is not an administrator");
        assertThat(users.findById(residentId).orElseThrow().getBuildingIds()).isEmpty();
    }
}
