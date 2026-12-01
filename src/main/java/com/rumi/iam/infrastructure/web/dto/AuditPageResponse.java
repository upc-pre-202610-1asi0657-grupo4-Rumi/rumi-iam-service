package com.rumi.iam.infrastructure.web.dto;

import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.repository.AuditTrail;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A page of the audit log (T10b), newest first. Ids, types, states and amounts only: never personal data.
 */
@Schema(description = "A page of the audit log, newest first")
public record AuditPageResponse(List<Item> items, int page, int size, long totalElements, int totalPages) {

    public static AuditPageResponse of(AuditTrail.Page page) {
        return new AuditPageResponse(page.items().stream().map(Item::of).toList(), page.page(), page.size(),
                page.totalElements(), page.totalPages());
    }

    @Schema(name = "AuditEntryItem", description = "One entry of the audit log")
    public record Item(
            @Schema(example = "2b9c1d3e-4f5a-4b6c-8d7e-9f0a1b2c3d4e") UUID id,
            @Schema(example = "PLATFORM_USER_SUSPENDED") String type,
            @Schema(description = "Service that recorded it", example = "iam") String source,
            @Schema(example = "2026-11-29T15:00:00Z") Instant occurredAt,
            @Schema(description = "Who did it; null for the system") UUID actorId,
            @Schema(description = "Role of the actor; null for the system or when another service recorded it",
                    example = "PLATFORM_ADMIN") String actorRole,
            UUID subjectUserId,
            UUID subjectBuildingId,
            @Schema(description = "Reason given for a platform action; null otherwise",
                    example = "El usuario reporto el robo de su celular (ticket 1234)") String reason,
            @Schema(description = "Ids, states and amounts", example = "{\"statusBefore\":\"ACTIVE\",\"statusAfter\":\"SUSPENDED\"}")
            Map<String, Object> details
    ) {

        static Item of(AuditEntry entry) {
            return new Item(entry.id(), entry.type(), entry.source(), entry.occurredAt(), entry.actorId(),
                    entry.actorRole() == null ? null : entry.actorRole().name(), entry.subjectUserId(),
                    entry.subjectBuildingId(), entry.reason(), entry.details());
        }
    }
}
