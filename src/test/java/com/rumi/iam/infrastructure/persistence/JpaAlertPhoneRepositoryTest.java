package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.PostgresTestContainer;
import com.rumi.iam.UserFixtures;
import com.rumi.iam.domain.model.AlertPhone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({PostgresTestContainer.class, JpaUserRepository.class, JpaAlertPhoneRepository.class})
class JpaAlertPhoneRepositoryTest {

    private static final String MOBILE = "+51987654321";

    @Autowired
    private JpaUserRepository users;

    @Autowired
    private JpaAlertPhoneRepository repository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void registerTheUser() {
        users.save(UserFixtures.administrator());
    }

    @Test
    void savesReplacesAndDeletesTheAlertPhoneOfAUser() {
        repository.save(new AlertPhone(UserFixtures.USER_ID, MOBILE, AlertPhone.CONSENT_VERSION,
                UserFixtures.CREATED_AT));
        repository.save(new AlertPhone(UserFixtures.USER_ID, "+51912345678", AlertPhone.CONSENT_VERSION,
                UserFixtures.CREATED_AT.plusSeconds(60)));

        AlertPhone found = repository.findByUserId(UserFixtures.USER_ID).orElseThrow();
        assertThat(found.getPhone()).isEqualTo("+51912345678");
        assertThat(found.getConsentedAt()).isEqualTo(UserFixtures.CREATED_AT.plusSeconds(60));

        repository.deleteByUserId(UserFixtures.USER_ID);
        assertThat(repository.findByUserId(UserFixtures.USER_ID)).isEmpty();
    }

    @Test
    void theDatabaseAcceptsOnlyPeruvianMobilesInE164() {
        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO user_alert_phones VALUES (?, ?, ?, now())",
                UserFixtures.USER_ID, "987654321", AlertPhone.CONSENT_VERSION))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
