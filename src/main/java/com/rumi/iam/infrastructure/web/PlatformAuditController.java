package com.rumi.iam.infrastructure.web;

import com.rumi.iam.application.AuditTrailApplicationService;
import com.rumi.iam.application.PlatformActor;
import com.rumi.iam.infrastructure.web.dto.AuditPageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * The audit log for the staff of Rumi (T10b), for both platform roles: the timeline of a user and the actions of the
 * platform. Read only; it holds ids, types, states and amounts, never personal data.
 */
@RestController
@RequestMapping("/api/v1/platform/audit")
@Tag(name = "Platform: audit", description = "Audit log of the platform (T10)")
@ApiResponse(responseCode = "200", description = "A page of the log, newest first")
@ApiResponse(responseCode = "400", description = "Invalid page, size (1 to 100), period (from before to) or type",
        content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "401", description = "No valid X-User-Id: the request did not come through the gateway")
@ApiResponse(responseCode = "403", description = "Not a platform role")
public class PlatformAuditController {

    private final AuditTrailApplicationService auditTrail;

    public PlatformAuditController(AuditTrailApplicationService auditTrail) {
        this.auditTrail = auditTrail;
    }

    @Operation(summary = "Actions of the platform",
            description = "Everything the staff of Rumi did (and what the platform did on its own, such as the expiry "
                    + "of a support account): every type PLATFORM_*. Filters are optional.")
    @GetMapping
    public AuditPageResponse platformActions(
            @Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
            @Parameter(description = "Only the actions of this member of the staff") @RequestParam(required = false)
            UUID actorId,
            @Parameter(description = "Only the actions on this user") @RequestParam(required = false)
            UUID subjectUserId,
            @Parameter(description = "Only these types, for example PLATFORM_USER_SUSPENDED")
            @RequestParam(required = false) Set<String> types,
            @Parameter(description = "From this instant (inclusive)", example = "2026-11-01T00:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @Parameter(description = "Until this instant (exclusive)", example = "2026-12-01T00:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return AuditPageResponse.of(
                auditTrail.platformActions(actor, actorId, subjectUserId, types, from, to, page, size));
    }

    @Operation(summary = "Timeline of a user",
            description = "Everything recorded about the user, by IAM and by the other services: registration, "
                    + "sign-ins, buildings, invitations, subscriptions, payments, alerts and the actions of the staff.")
    @GetMapping("/users/{userId}")
    public AuditPageResponse timeline(
            @Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
            @PathVariable UUID userId,
            @Parameter(description = "Only these types, for example USER_SIGNED_IN")
            @RequestParam(required = false) Set<String> types,
            @Parameter(description = "From this instant (inclusive)", example = "2026-11-01T00:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @Parameter(description = "Until this instant (exclusive)", example = "2026-12-01T00:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return AuditPageResponse.of(auditTrail.timeline(actor, userId, types, from, to, page, size));
    }
}
