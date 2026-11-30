package com.rumi.iam.application;

import java.util.List;
import com.rumi.iam.domain.event.AlertContactChanged;
import com.rumi.iam.domain.event.IamEventOutbox;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.repository.AlertPhoneRepository;
import com.rumi.iam.domain.repository.DeviceTokenRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/**
 * Stores AlertContactChanged in the outbox with the current contact of a user: its email, its devices, its alert
 * phone (only with consent) and all its buildings. It must run inside the transaction of the change. A user without
 * buildings publishes nothing: Notification holds nothing for it.
 */
@Component
public class AlertContactPublisher {

    private final DeviceTokenRepository deviceTokens;
    private final AlertPhoneRepository alertPhones;
    private final IamEventOutbox outbox;

    public AlertContactPublisher(DeviceTokenRepository deviceTokens, AlertPhoneRepository alertPhones,
                                 IamEventOutbox outbox) {
        this.deviceTokens = deviceTokens;
        this.alertPhones = alertPhones;
        this.outbox = outbox;
    }

    /**
     * Announces that the user has no buildings left (it was anonymized, T10c): Notification deletes everything it
     * holds for it (email, devices, phone).
     */
    public void forget(UUID userId, Instant now) {
        outbox.add(new AlertContactChanged(UUID.randomUUID(), userId, List.of(), null, null, List.of(), now));
    }

    public void publish(User user, Instant now) {
        if (user.getBuildingIds().isEmpty()) {
            return;
        }
        outbox.add(AlertContactChanged.of(user, deviceTokens.findByUserId(user.getId()),
                alertPhones.findByUserId(user.getId()), UUID.randomUUID(), now));
    }
}
