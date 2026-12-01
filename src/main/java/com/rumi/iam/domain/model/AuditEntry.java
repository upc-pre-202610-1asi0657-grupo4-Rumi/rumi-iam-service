package com.rumi.iam.domain.model;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * One line of the audit log (T10): something that happened to a user or a building, or that the staff of Rumi did.
 * It holds ids, types, amounts and states only, never personal data (no names, emails or phones): the subject is a
 * UUID, which stays as the anonymous id of the user after it is anonymized. {@code eventId} makes it idempotent when it
 * comes from an event of another service.
 *
 * @param subjectUserId     the user it is about; null if it is about a building only
 * @param subjectBuildingId the building it is about; null if none
 * @param actorId           who did it; null for the system (for example, the expiry of a support account)
 * @param actorRole         the role of the actor; null for the system
 * @param type              what happened, for example PLATFORM_SESSIONS_REVOKED
 * @param source            the service that recorded it (iam, building, billing, notification)
 * @param reason            the reason the staff gave for a platform action; null otherwise
 * @param details           ids, states and amounts; never personal data
 */
public record AuditEntry(UUID id, UUID eventId, UUID subjectUserId, UUID subjectBuildingId, UUID actorId,
                         Role actorRole, String type, String source, Instant occurredAt, String reason,
                         Map<String, Object> details) {

    public static final int MAX_REASON_LENGTH = 500;
    /** Prefix of the types of the actions of the staff of Rumi and of the platform itself. */
    public static final String PLATFORM_TYPE_PREFIX = "PLATFORM_";

    public static final String USER_REGISTERED = "USER_REGISTERED";
    public static final String USER_SIGNED_IN = "USER_SIGNED_IN";
    public static final String USER_ACTIVATED = "USER_ACTIVATED";
    public static final String BUILDING_REGISTERED = "BUILDING_REGISTERED";
    public static final String RESIDENT_JOINED_BUILDING = "RESIDENT_JOINED_BUILDING";
    public static final String INVITATION_CREATED = "INVITATION_CREATED";
    public static final String SUBSCRIPTION_CHANGED = "SUBSCRIPTION_CHANGED";
    public static final String PLATFORM_SUBSCRIPTION_CORRECTED = "PLATFORM_SUBSCRIPTION_CORRECTED";
    public static final String PAYMENT_RECORDED = "PAYMENT_RECORDED";
    public static final String ALERT_ACKNOWLEDGED = "ALERT_ACKNOWLEDGED";
    public static final String ALERT_RESOLVED = "ALERT_RESOLVED";

    public AuditEntry {
        Objects.requireNonNull(id, "Audit entry id is required");
        Objects.requireNonNull(eventId, "Audit event id is required");
        if (type == null || type.isBlank() || source == null || source.isBlank()) {
            throw new IllegalArgumentException("Audit type and source are required");
        }
        Objects.requireNonNull(occurredAt, "Audit time is required");
        if (reason != null && reason.length() > MAX_REASON_LENGTH) {
            throw new IllegalArgumentException("Reason must have at most " + MAX_REASON_LENGTH + " characters");
        }
        details = details == null ? Map.of() : Map.copyOf(details);
    }

    /** Something a user did in IAM on its own account (it is the actor and the subject). */
    public static AuditEntry userAction(UUID userId, Role role, String type, Map<String, Object> details,
                                        Instant now) {
        return new AuditEntry(UUID.randomUUID(), UUID.randomUUID(), userId, null, userId, role, type, "iam", now,
                null, details);
    }

    /**
     * Something another service announced with an event. The eventId of the event is kept, so the same event delivered
     * twice is recorded once. The role of the actor is not known here.
     */
    public static AuditEntry fromEvent(UUID eventId, String source, String type, UUID subjectUserId,
                                       UUID subjectBuildingId, UUID actorId, Instant occurredAt,
                                       Map<String, Object> details) {
        return new AuditEntry(UUID.randomUUID(), eventId, subjectUserId, subjectBuildingId, actorId, null, type,
                source, occurredAt, null, details);
    }

    public boolean isPlatformAction() {
        return type.startsWith(PLATFORM_TYPE_PREFIX);
    }

    /** An action of IAM on a user: of the staff of Rumi ({@code actorId}) or of the system (null actor). */
    public static AuditEntry iamAction(UUID actorId, Role actorRole, UUID subjectUserId, String type, String reason,
                                       Map<String, Object> details, Instant now) {
        return new AuditEntry(UUID.randomUUID(), UUID.randomUUID(), subjectUserId, null, actorId, actorRole, type,
                "iam", now, reason, details);
    }
}
