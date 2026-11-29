package com.rumi.iam.domain.event;

import com.rumi.iam.UserFixtures;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AlertContactChangedTest {

    private static final UUID BUILDING_A = UUID.fromString("1f2e3d4c-5b6a-4978-8695-a4b3c2d1e0f9");
    private static final UUID BUILDING_B = UUID.fromString("7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d");
    private static final Instant NOW = Instant.parse("2026-11-28T06:00:00Z");

    @Test
    void carriesTheEmailAndAllTheBuildingsOfTheUser() {
        UUID eventId = UUID.randomUUID();

        AlertContactChanged event = AlertContactChanged.of(
                UserFixtures.administrator().linkBuilding(BUILDING_B).linkBuilding(BUILDING_A), eventId, NOW);

        assertThat(event.eventId()).isEqualTo(eventId);
        assertThat(event.userId()).isEqualTo(UserFixtures.USER_ID);
        assertThat(event.buildingIds()).containsExactly(BUILDING_A, BUILDING_B);
        assertThat(event.email()).isEqualTo(UserFixtures.administrator().getEmail().value());
        assertThat(event.occurredAt()).isEqualTo(NOW);
    }

    @Test
    void withoutBuildingsTheEmailIsNotSent() {
        AlertContactChanged event = AlertContactChanged.of(UserFixtures.administrator(), UUID.randomUUID(), NOW);

        assertThat(event.buildingIds()).isEmpty();
        assertThat(event.email()).isNull();
    }

    @Test
    void anEmailIsRequiredWhileTheUserHasBuildings() {
        List<UUID> buildings = List.of(BUILDING_A);
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> new AlertContactChanged(eventId, userId, buildings, null, NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("An email is required while the user belongs to a building");
    }

    @Test
    void toStringMasksTheAddress() {
        AlertContactChanged event = new AlertContactChanged(
                UUID.randomUUID(), UUID.randomUUID(), List.of(BUILDING_A), "ana.torres@rumi.pe", NOW);

        assertThat(event.toString()).contains("email=a***@rumi.pe").doesNotContain("ana.torres");
    }
}
