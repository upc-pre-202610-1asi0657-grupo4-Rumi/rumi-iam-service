package com.rumi.iam.infrastructure.messaging.rabbitmq;

import java.time.Instant;
import java.util.UUID;

/**
 * JSON published by rumi-building-service on rumi.building-management.events with routing key
 * building-management.resident.joined when a resident accepts an invitation. occupancy (OWNER or TENANT) and
 * invitationId are informative for IAM. Unknown fields are ignored, so the publisher can add fields.
 */
public record ResidentJoinedBuildingMessage(UUID eventId, UUID buildingId, UUID residentId, UUID invitationId,
                                            String occupancy, Instant occurredAt) {

    boolean isComplete() {
        return eventId != null && buildingId != null && residentId != null && occurredAt != null;
    }
}
