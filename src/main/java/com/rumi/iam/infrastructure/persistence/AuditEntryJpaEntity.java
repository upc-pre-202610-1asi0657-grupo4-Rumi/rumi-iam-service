package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.domain.model.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_entries")
public class AuditEntryJpaEntity {

    @Id
    private UUID id;

    @Column(name = "event_id", nullable = false, unique = true)
    private UUID eventId;

    @Column(name = "subject_user_id")
    private UUID subjectUserId;

    @Column(name = "subject_building_id")
    private UUID subjectBuildingId;

    @Column(name = "actor_id")
    private UUID actorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_role", length = 20)
    private Role actorRole;

    @Column(nullable = false, length = 60)
    private String type;

    @Column(nullable = false, length = 30)
    private String source;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(length = 500)
    private String reason;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String details;

    protected AuditEntryJpaEntity() {
    }

    @SuppressWarnings("java:S107")
    AuditEntryJpaEntity(UUID id, UUID eventId, UUID subjectUserId, UUID subjectBuildingId, UUID actorId,
                        Role actorRole, String type, String source, Instant occurredAt, String reason,
                        String details) {
        this.id = id;
        this.eventId = eventId;
        this.subjectUserId = subjectUserId;
        this.subjectBuildingId = subjectBuildingId;
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.type = type;
        this.source = source;
        this.occurredAt = occurredAt;
        this.reason = reason;
        this.details = details;
    }

    UUID getId() {
        return id;
    }

    UUID getEventId() {
        return eventId;
    }

    UUID getSubjectUserId() {
        return subjectUserId;
    }

    UUID getSubjectBuildingId() {
        return subjectBuildingId;
    }

    UUID getActorId() {
        return actorId;
    }

    Role getActorRole() {
        return actorRole;
    }

    String getType() {
        return type;
    }

    String getSource() {
        return source;
    }

    Instant getOccurredAt() {
        return occurredAt;
    }

    String getReason() {
        return reason;
    }

    String getDetails() {
        return details;
    }
}
