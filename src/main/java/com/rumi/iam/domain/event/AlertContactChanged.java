package com.rumi.iam.domain.event;

import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.service.EmailMessage;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The address where a user gets the alerts of its buildings, with the full list of those buildings (a snapshot, not
 * a delta). Notification replaces what it holds for the user with it, so a later event with fewer buildings, or with
 * none, deletes what is no longer needed. Without buildings the email is null: it is not needed for anything
 * (Ley 29733, minimization). The email is used only to send alerts.
 * <p>
 * Published when the user joins a building; later also when it changes its email or leaves a building.
 */
public record AlertContactChanged(UUID eventId, UUID userId, List<UUID> buildingIds, String email,
                                  Instant occurredAt) {

    public static final String EVENT_TYPE = "AlertContactChanged";

    public AlertContactChanged {
        Objects.requireNonNull(eventId, "Event id is required");
        Objects.requireNonNull(userId, "User id is required");
        buildingIds = List.copyOf(Objects.requireNonNull(buildingIds, "Building ids are required"));
        Objects.requireNonNull(occurredAt, "Occurrence time is required");
        if (!buildingIds.isEmpty() && email == null) {
            throw new IllegalArgumentException("An email is required while the user belongs to a building");
        }
        if (buildingIds.isEmpty()) {
            email = null;
        }
    }

    /**
     * The current contact of the user: its email and all its buildings, in a stable order.
     */
    public static AlertContactChanged of(User user, UUID eventId, Instant occurredAt) {
        List<UUID> buildings = user.getBuildingIds().stream().sorted().toList();
        return new AlertContactChanged(eventId, user.getId(), buildings, user.getEmail().value(), occurredAt);
    }

    /** Never prints the address. */
    @Override
    public String toString() {
        return "AlertContactChanged[eventId=" + eventId + ", userId=" + userId + ", buildingIds=" + buildingIds
                + ", email=" + (email == null ? null : EmailMessage.mask(email)) + ", occurredAt=" + occurredAt + "]";
    }
}
