package com.rumi.iam.application;

import com.rumi.iam.MutableClock;
import com.rumi.iam.UserFixtures;
import com.rumi.iam.domain.model.AlertPhone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AlertPhoneApplicationServiceTest {

    private static final UUID BUILDING_ID = UUID.fromString("7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d");
    private static final String MOBILE = "+51987654321";
    private static final String OTHER_MOBILE = "+51912345678";

    private InMemoryAlertPhoneRepository phones;
    private InMemoryUserRepository users;
    private RecordingIamEventOutbox outbox;
    private MutableClock clock;
    private AlertPhoneApplicationService service;

    @BeforeEach
    void createService() {
        phones = new InMemoryAlertPhoneRepository();
        users = new InMemoryUserRepository();
        outbox = new RecordingIamEventOutbox();
        clock = new MutableClock(UserFixtures.CREATED_AT);
        service = new AlertPhoneApplicationService(phones, users,
                new AlertContactPublisher(new InMemoryDeviceTokenRepository(), phones, outbox), clock);
    }

    @Test
    void theConsentOfAMemberOfABuildingPublishesItsPhone() {
        users.save(UserFixtures.administrator().linkBuilding(BUILDING_ID));

        AlertPhone stored = service.consent(UserFixtures.USER_ID, MOBILE, true, AlertPhone.CONSENT_VERSION);

        assertThat(stored.getConsentedAt()).isEqualTo(UserFixtures.CREATED_AT);
        assertThat(phones.findByUserId(UserFixtures.USER_ID)).contains(stored);
        assertThat(outbox.events).singleElement().satisfies(event -> {
            assertThat(event.userId()).isEqualTo(UserFixtures.USER_ID);
            assertThat(event.phone()).isEqualTo(MOBILE);
            assertThat(event.buildingIds()).containsExactly(BUILDING_ID);
        });
    }

    @Test
    void withoutConsentNothingIsStored() {
        users.save(UserFixtures.administrator().linkBuilding(BUILDING_ID));

        assertThatThrownBy(() -> service.consent(UserFixtures.USER_ID, MOBILE, false, AlertPhone.CONSENT_VERSION))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("explicit consent");
        assertThat(phones.findByUserId(UserFixtures.USER_ID)).isEmpty();
        assertThat(outbox.events).isEmpty();
    }

    @Test
    void consentingAgainWithTheSameNumberRefreshesTheConsentAndPublishesNothing() {
        users.save(UserFixtures.administrator().linkBuilding(BUILDING_ID));
        service.consent(UserFixtures.USER_ID, MOBILE, true, AlertPhone.CONSENT_VERSION);
        clock.advance(Duration.ofDays(1));

        service.consent(UserFixtures.USER_ID, MOBILE, true, AlertPhone.CONSENT_VERSION);

        assertThat(phones.findByUserId(UserFixtures.USER_ID).orElseThrow().getConsentedAt())
                .isEqualTo(UserFixtures.CREATED_AT.plus(Duration.ofDays(1)));
        assertThat(outbox.events).hasSize(1);

        service.consent(UserFixtures.USER_ID, OTHER_MOBILE, true, AlertPhone.CONSENT_VERSION);
        assertThat(outbox.events).hasSize(2);
        assertThat(outbox.events.getLast().phone()).isEqualTo(OTHER_MOBILE);
    }

    @Test
    void withdrawingDeletesTheNumberAndPublishesTheContactWithoutIt() {
        users.save(UserFixtures.administrator().linkBuilding(BUILDING_ID));
        service.consent(UserFixtures.USER_ID, MOBILE, true, AlertPhone.CONSENT_VERSION);

        service.withdraw(UserFixtures.USER_ID);
        service.withdraw(UserFixtures.USER_ID);

        assertThat(phones.findByUserId(UserFixtures.USER_ID)).isEmpty();
        assertThat(outbox.events).hasSize(2);
        assertThat(outbox.events.getLast().phone()).isNull();
        assertThat(outbox.events.getLast().email()).isNotNull();
    }

    @Test
    void aUserWithoutBuildingsKeepsItsNumberButPublishesNothing() {
        users.save(UserFixtures.administrator());

        service.consent(UserFixtures.USER_ID, MOBILE, true, AlertPhone.CONSENT_VERSION);

        assertThat(phones.findByUserId(UserFixtures.USER_ID)).isPresent();
        assertThat(outbox.events).isEmpty();
    }

    @Test
    void theConsentIsStoredInWholeSeconds() {
        users.save(UserFixtures.administrator());
        clock.setInstant(Instant.parse("2026-10-29T15:00:00.122094500Z"));

        AlertPhone stored = service.consent(UserFixtures.USER_ID, MOBILE, true, AlertPhone.CONSENT_VERSION);

        assertThat(stored.getConsentedAt()).isEqualTo(UserFixtures.CREATED_AT);
    }

    @Test
    void aUserThatNoLongerExistsCannotConsent() {
        assertThatThrownBy(() -> service.consent(UserFixtures.USER_ID, MOBILE, true, AlertPhone.CONSENT_VERSION))
                .isInstanceOf(InvalidAccessTokenException.class);
    }
}
