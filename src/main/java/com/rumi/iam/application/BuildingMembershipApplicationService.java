package com.rumi.iam.application;

import com.rumi.iam.domain.event.AlertContactChanged;
import com.rumi.iam.domain.event.IamEventOutbox;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.repository.DeviceTokenRepository;
import com.rumi.iam.domain.repository.ProcessedEventRepository;
import com.rumi.iam.domain.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Links users to their buildings from the events of Building Management. Idempotent twice over: an eventId that
 * was already applied is discarded, and linking a building the user already has changes nothing.
 * <p>
 * A new link also stores AlertContactChanged (email, devices and buildings) in the outbox, in the same transaction,
 * so that Notification emails and pushes the alerts of the building to the user.
 */
@Service
public class BuildingMembershipApplicationService {

    static final String BUILDING_REGISTERED = "BuildingRegistered";
    static final String RESIDENT_JOINED_BUILDING = "ResidentJoinedBuilding";

    private final UserRepository userRepository;
    private final ProcessedEventRepository processedEvents;
    private final DeviceTokenRepository deviceTokens;
    private final IamEventOutbox outbox;
    private final Clock clock;

    public BuildingMembershipApplicationService(UserRepository userRepository,
                                                ProcessedEventRepository processedEvents,
                                                DeviceTokenRepository deviceTokens, IamEventOutbox outbox,
                                                Clock clock) {
        this.userRepository = userRepository;
        this.processedEvents = processedEvents;
        this.deviceTokens = deviceTokens;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Applies BuildingRegistered: the administrator who registered the building is linked to it.
     *
     * @return false if the event had already been applied
     * @throws MembershipRejectedException if the user does not exist or is not an administrator
     */
    @Transactional
    public boolean linkAdministrator(UUID eventId, UUID buildingId, UUID administratorId) {
        return link(eventId, BUILDING_REGISTERED, buildingId, administratorId, Role.ADMINISTRATOR);
    }

    /**
     * Applies ResidentJoinedBuilding: the resident who accepted an invitation is linked to the building.
     *
     * @return false if the event had already been applied
     * @throws MembershipRejectedException if the user does not exist or is not a resident
     */
    @Transactional
    public boolean linkResident(UUID eventId, UUID buildingId, UUID residentId) {
        return link(eventId, RESIDENT_JOINED_BUILDING, buildingId, residentId, Role.RESIDENT);
    }

    private boolean link(UUID eventId, String eventType, UUID buildingId, UUID userId, Role expectedRole) {
        if (processedEvents.isProcessed(eventId)) {
            return false;
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new MembershipRejectedException("User " + userId + " does not exist"));
        if (user.getRole() != expectedRole) {
            throw new MembershipRejectedException("User " + userId + " is not " + article(expectedRole));
        }
        Instant now = clock.instant();
        if (!user.belongsTo(buildingId)) {
            User linked = userRepository.save(user.linkBuilding(buildingId));
            outbox.add(AlertContactChanged.of(linked, deviceTokens.findByUserId(userId), UUID.randomUUID(), now));
        }
        processedEvents.markProcessed(eventId, eventType, now);
        return true;
    }

    private static String article(Role role) {
        return role == Role.ADMINISTRATOR ? "an administrator" : "a resident";
    }
}
