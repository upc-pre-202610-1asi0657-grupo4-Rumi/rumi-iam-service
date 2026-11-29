package com.rumi.iam.application;

import com.rumi.iam.domain.model.DevicePlatform;
import com.rumi.iam.domain.event.AlertContactChanged;
import com.rumi.iam.domain.event.IamEventOutbox;
import com.rumi.iam.domain.model.DeviceToken;
import com.rumi.iam.domain.repository.DeviceTokenRepository;
import com.rumi.iam.domain.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Registers the Firebase token of a device of the signed-in user, so that Notification can push to it (US14).
 * <p>
 * When the devices of a user change (a new device, a device that moved from another user, or another platform),
 * IAM stores AlertContactChanged in the outbox, in the same transaction, for every user whose devices changed and
 * who belongs to a building. Refreshing a known device (the app asks Firebase for its token on every start)
 * publishes nothing.
 */
@Service
public class DeviceTokenApplicationService {

    private final DeviceTokenRepository deviceTokenRepository;
    private final UserRepository userRepository;
    private final IamEventOutbox outbox;
    private final Clock clock;

    public DeviceTokenApplicationService(DeviceTokenRepository deviceTokenRepository, UserRepository userRepository,
                                         IamEventOutbox outbox, Clock clock) {
        this.deviceTokenRepository = deviceTokenRepository;
        this.userRepository = userRepository;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Stores a new device, or refreshes a known one. A token already registered by another user (the phone
     * changed account) moves to {@code userId}.
     */
    @Transactional
    public RegisteredDeviceToken register(UUID userId, String token, DevicePlatform platform) {
        Instant now = clock.instant();
        Optional<DeviceToken> known = deviceTokenRepository.findByToken(token);
        if (known.isEmpty()) {
            DeviceToken created = deviceTokenRepository.save(
                    DeviceToken.register(UUID.randomUUID(), userId, token, platform, now));
            publishContactOf(userId, now);
            return new RegisteredDeviceToken(created, true);
        }
        DeviceToken previous = known.get();
        DeviceToken refreshed = deviceTokenRepository.save(previous.refreshFor(userId, platform, now));
        if (!previous.belongsTo(userId)) {
            publishContactOf(previous.getUserId(), now);
            publishContactOf(userId, now);
        } else if (previous.getPlatform() != platform) {
            publishContactOf(userId, now);
        }
        return new RegisteredDeviceToken(refreshed, false);
    }

    private void publishContactOf(UUID userId, Instant now) {
        userRepository.findById(userId)
                .filter(user -> !user.getBuildingIds().isEmpty())
                .ifPresent(user -> outbox.add(AlertContactChanged.of(
                        user, deviceTokenRepository.findByUserId(userId), UUID.randomUUID(), now)));
    }
}
