package com.rumi.iam.domain.event;

import com.rumi.iam.UserFixtures;
import com.rumi.iam.domain.model.AlertPhone;
import com.rumi.iam.domain.model.DevicePlatform;
import com.rumi.iam.domain.model.DeviceToken;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AlertContactChangedTest {

    private static final UUID BUILDING_A = UUID.fromString("1f2e3d4c-5b6a-4978-8695-a4b3c2d1e0f9");
    private static final UUID BUILDING_B = UUID.fromString("7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d");
    private static final Instant NOW = Instant.parse("2026-11-28T06:00:00Z");
    private static final String PHONE_TOKEN = "fcm-token-of-the-phone:APA91bH";
    private static final String BROWSER_TOKEN = "fcm-token-of-the-browser:APA91bK";
    private static final String MOBILE = "+51987654321";

    @Test
    void carriesTheEmailTheDevicesAndAllTheBuildingsOfTheUser() {
        UUID eventId = UUID.randomUUID();
        DeviceToken browser = DeviceToken.register(UUID.randomUUID(), UserFixtures.USER_ID, BROWSER_TOKEN,
                DevicePlatform.WEB, NOW.plusSeconds(60));
        DeviceToken phone = DeviceToken.register(UUID.randomUUID(), UserFixtures.USER_ID, PHONE_TOKEN,
                DevicePlatform.ANDROID, NOW);

        AlertContactChanged event = AlertContactChanged.of(
                UserFixtures.administrator().linkBuilding(BUILDING_B).linkBuilding(BUILDING_A),
                List.of(browser, phone), Optional.of(new AlertPhone(UserFixtures.USER_ID, MOBILE,
                        AlertPhone.CONSENT_VERSION, NOW)), eventId, NOW);

        assertThat(event.eventId()).isEqualTo(eventId);
        assertThat(event.userId()).isEqualTo(UserFixtures.USER_ID);
        assertThat(event.buildingIds()).containsExactly(BUILDING_A, BUILDING_B);
        assertThat(event.email()).isEqualTo(UserFixtures.administrator().getEmail().value());
        assertThat(event.phone()).isEqualTo(MOBILE);
        assertThat(event.devices()).containsExactly(
                new AlertContactChanged.Device(PHONE_TOKEN, "ANDROID", NOW),
                new AlertContactChanged.Device(BROWSER_TOKEN, "WEB", NOW.plusSeconds(60)));
        assertThat(event.occurredAt()).isEqualTo(NOW);
    }

    @Test
    void leavesOutTheDevicesOfOtherUsers() {
        DeviceToken someoneElses = DeviceToken.register(UUID.randomUUID(), UUID.randomUUID(), PHONE_TOKEN,
                DevicePlatform.ANDROID, NOW);

        AlertContactChanged event = AlertContactChanged.of(UserFixtures.administrator().linkBuilding(BUILDING_A),
                List.of(someoneElses), Optional.of(new AlertPhone(UUID.randomUUID(), MOBILE,
                        AlertPhone.CONSENT_VERSION, NOW)), UUID.randomUUID(), NOW);

        assertThat(event.devices()).isEmpty();
        assertThat(event.phone()).isNull();
    }

    @Test
    void withoutBuildingsNeitherTheEmailNorTheDevicesAreSent() {
        DeviceToken phone = DeviceToken.register(UUID.randomUUID(), UserFixtures.USER_ID, PHONE_TOKEN,
                DevicePlatform.ANDROID, NOW);

        AlertContactChanged event = AlertContactChanged.of(UserFixtures.administrator(), List.of(phone),
                Optional.of(new AlertPhone(UserFixtures.USER_ID, MOBILE, AlertPhone.CONSENT_VERSION, NOW)),
                UUID.randomUUID(), NOW);

        assertThat(event.buildingIds()).isEmpty();
        assertThat(event.email()).isNull();
        assertThat(event.phone()).isNull();
        assertThat(event.devices()).isEmpty();
    }

    @Test
    void anEmailIsRequiredWhileTheUserHasBuildings() {
        List<UUID> buildings = List.of(BUILDING_A);
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        List<AlertContactChanged.Device> devices = List.of();

        assertThatThrownBy(() -> new AlertContactChanged(eventId, userId, buildings, null, null, devices, NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("An email is required while the user belongs to a building");
    }

    @Test
    void onlyAPeruvianMobileInE164IsAnAlertPhone() {
        List<UUID> buildings = List.of(BUILDING_A);
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        List<AlertContactChanged.Device> devices = List.of();

        assertThatThrownBy(() -> new AlertContactChanged(eventId, userId, buildings, "ana@rumi.pe", "987654321",
                devices, NOW)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void toStringMasksTheAddressAndThePhoneAndLeavesOutTheTokens() {
        AlertContactChanged event = new AlertContactChanged(UUID.randomUUID(), UUID.randomUUID(), List.of(BUILDING_A),
                "ana.torres@rumi.pe", MOBILE, List.of(new AlertContactChanged.Device(PHONE_TOKEN, "ANDROID", NOW)),
                NOW);

        assertThat(event.toString()).contains("email=a***@rumi.pe").contains("phone=+51******321")
                .contains("devices=1").doesNotContain("ana.torres").doesNotContain(MOBILE)
                .doesNotContain(PHONE_TOKEN);
    }
}
