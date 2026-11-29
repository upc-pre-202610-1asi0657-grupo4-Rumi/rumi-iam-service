package com.rumi.iam.application;

import com.rumi.iam.domain.model.AlertPhone;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.repository.AlertPhoneRepository;
import com.rumi.iam.domain.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

/**
 * The alert phone of the signed-in user: the mobile number where it accepted to get the SMS of the emergency alerts
 * of its buildings (Ley 29733: explicit consent, a single purpose, and withdrawing it deletes the number).
 * <p>
 * When the number changes, or the user gives or withdraws it, IAM stores AlertContactChanged in the outbox in the
 * same transaction (only if the user belongs to a building), so that Notification starts or stops sending it SMS.
 * Consenting again with the same number refreshes the consent and publishes nothing.
 */
@Service
public class AlertPhoneApplicationService {

    private final AlertPhoneRepository alertPhones;
    private final UserRepository users;
    private final AlertContactPublisher alertContacts;
    private final Clock clock;

    public AlertPhoneApplicationService(AlertPhoneRepository alertPhones, UserRepository users,
                                        AlertContactPublisher alertContacts, Clock clock) {
        this.alertPhones = alertPhones;
        this.users = users;
        this.alertContacts = alertContacts;
        this.clock = clock;
    }

    /**
     * Stores the number with the consent of the user to the current text.
     *
     * @throws IllegalArgumentException    if the number is not a Peruvian mobile in E.164, or the consent is missing
     *                                     or is for another version of the text
     * @throws InvalidAccessTokenException if the user no longer exists
     */
    @Transactional
    public AlertPhone consent(UUID userId, String phone, boolean smsConsent, String consentVersion) {
        if (!smsConsent) {
            throw new IllegalArgumentException("The SMS of emergency alerts need the explicit consent of the user");
        }
        User user = users.findById(userId).orElseThrow(InvalidAccessTokenException::new);
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        AlertPhone consented = AlertPhone.consent(userId, phone, consentVersion, now);
        Optional<AlertPhone> previous = alertPhones.findByUserId(userId);
        AlertPhone saved = alertPhones.save(consented);
        if (previous.isEmpty() || !previous.get().sameNumberAs(consented)) {
            alertContacts.publish(user, now);
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public Optional<AlertPhone> find(UUID userId) {
        return alertPhones.findByUserId(userId);
    }

    /**
     * Withdraws the consent and deletes the number. Withdrawing twice changes nothing.
     */
    @Transactional
    public void withdraw(UUID userId) {
        if (alertPhones.findByUserId(userId).isEmpty()) {
            return;
        }
        alertPhones.deleteByUserId(userId);
        users.findById(userId).ifPresent(user ->
                alertContacts.publish(user, clock.instant().truncatedTo(ChronoUnit.SECONDS)));
    }
}
