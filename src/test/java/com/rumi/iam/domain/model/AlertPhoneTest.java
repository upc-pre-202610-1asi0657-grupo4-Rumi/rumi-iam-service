package com.rumi.iam.domain.model;

import com.rumi.iam.UserFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AlertPhoneTest {

    private static final Instant NOW = UserFixtures.CREATED_AT;
    private static final String MOBILE = "+51987654321";

    @Test
    void storesAPeruvianMobileWithTheConsentToTheCurrentText() {
        AlertPhone phone = AlertPhone.consent(UserFixtures.USER_ID, MOBILE, AlertPhone.CONSENT_VERSION, NOW);

        assertThat(phone.getPhone()).isEqualTo(MOBILE);
        assertThat(phone.getConsentVersion()).isEqualTo("sms-emergencia-v1");
        assertThat(phone.getConsentedAt()).isEqualTo(NOW);
    }

    @ParameterizedTest
    @ValueSource(strings = {"987654321", "+5198765432", "+519876543210", "+51187654321", "+52987654321",
            "+51 987654321", "+51-987-654-321", ""})
    void anythingButAPeruvianMobileInE164IsRejected(String phone) {
        assertThatThrownBy(() -> AlertPhone.consent(UserFixtures.USER_ID, phone, AlertPhone.CONSENT_VERSION, NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The phone must be a Peruvian mobile number in E.164 (+519XXXXXXXX)");
    }

    @Test
    void theConsentMustBeToTheCurrentText() {
        assertThatThrownBy(() -> AlertPhone.consent(UserFixtures.USER_ID, MOBILE, "sms-emergencia-v0", NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sms-emergencia-v1");
    }

    @Test
    void neverPrintsTheWholeNumber() {
        AlertPhone phone = AlertPhone.consent(UserFixtures.USER_ID, MOBILE, AlertPhone.CONSENT_VERSION, NOW);

        assertThat(phone.maskedPhone()).isEqualTo("+51******321");
        assertThat(phone.toString()).contains("+51******321").doesNotContain(MOBILE);
    }
}
