package com.rumi.iam.infrastructure.web;

import com.rumi.iam.application.PlatformActor;
import com.rumi.iam.application.PlatformUserService;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.repository.PlatformUserDirectory;
import com.rumi.iam.infrastructure.web.dto.ChangeRoleRequest;
import com.rumi.iam.infrastructure.web.dto.CreatePlatformUserRequest;
import com.rumi.iam.infrastructure.web.dto.CreatedAccountResponse;
import com.rumi.iam.infrastructure.web.dto.PlatformConfirmedRequest;
import com.rumi.iam.infrastructure.web.dto.PlatformReasonRequest;
import com.rumi.iam.infrastructure.web.dto.PlatformUserDetailResponse;
import com.rumi.iam.infrastructure.web.dto.PlatformUserPageResponse;
import com.rumi.iam.infrastructure.web.dto.UpdatePlatformUserRequest;
import com.rumi.iam.infrastructure.web.dto.UserSummaryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.util.Locale;
import java.util.UUID;

/**
 * The users of Rumi for the staff (T10c). Reads, corrections of the name or the alert phone, and reset or activation
 * links are for both platform roles; creating a user, changing a role and anonymizing are for a PLATFORM_ADMIN. Every
 * write needs a reason and is audited; the destructive ones also the confirmation of their target.
 */
@RestController
@RequestMapping("/api/v1/platform/users")
@Tag(name = "Platform: users", description = "Account actions of the staff of Rumi (T10)")
@ApiResponse(responseCode = "400", description = "Invalid data, no reason or no confirmation of the target",
        content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "401", description = "No valid X-User-Id: the request did not come through the gateway")
@ApiResponse(responseCode = "403", description = "Not a platform role, or not a PLATFORM_ADMIN for its actions")
public class PlatformUserDirectoryController {

    private final PlatformUserService platformUsers;
    private final Clock clock;

    public PlatformUserDirectoryController(PlatformUserService platformUsers, Clock clock) {
        this.platformUsers = platformUsers;
        this.clock = clock;
    }

    @Operation(summary = "List users", description = "Filter by text (name or email), role, status and subscription; "
            + "order by createdAt, lastLoginAt or subscription. totalsByRole counts every role for the tabs.")
    @ApiResponse(responseCode = "200", description = "A page of users")
    @GetMapping
    public PlatformUserPageResponse list(
            @Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
            @Parameter(description = "Part of the name or the email") @RequestParam(required = false) String q,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) UserStatus status,
            @Parameter(description = "true: with an active subscription; false: without one")
            @RequestParam(required = false) Boolean subscribed,
            @Parameter(description = "createdAt (default), lastLoginAt or subscription")
            @RequestParam(defaultValue = "createdAt") String sort,
            @Parameter(description = "asc or desc (default)") @RequestParam(defaultValue = "desc") String dir,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return PlatformUserPageResponse.of(platformUsers.list(actor, new PlatformUserDirectory.UserQuery(
                q, role, status, subscribed, sort(sort), ascending(dir), page, size)));
    }

    @Operation(summary = "Totals of users",
            description = "Users per role and status, and the sign-ups of the last 12 months for the chart of the summary.")
    @ApiResponse(responseCode = "200", description = "The totals")
    @GetMapping("/summary")
    public UserSummaryResponse summary(@Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor) {
        return UserSummaryResponse.of(platformUsers.summary(actor));
    }

    @Operation(summary = "Detail of a user",
            description = "Its account, buildings, subscriptions and masked alert phone. No password and no data of "
                    + "any building (readings, alerts, photos).")
    @ApiResponse(responseCode = "200", description = "The user")
    @ApiResponse(responseCode = "404", description = "No user has that id")
    @GetMapping("/{userId}")
    public PlatformUserDetailResponse detail(@Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
                                             @PathVariable UUID userId) {
        return PlatformUserDetailResponse.of(platformUsers.detail(actor, userId), clock.instant());
    }

    @Operation(summary = "Correct the name or remove the alert phone",
            description = "Both platform roles. A new phone is never set here: it needs the consent of the user.")
    @ApiResponse(responseCode = "204", description = "Done; audited")
    @ApiResponse(responseCode = "409", description = "Nothing changes, no alert phone, a deleted user or a staff account")
    @PatchMapping("/{userId}")
    public ResponseEntity<Void> update(@Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
                                       @PathVariable UUID userId,
                                       @Valid @RequestBody UpdatePlatformUserRequest request) {
        platformUsers.update(actor, userId, request.fullName(), request.removesAlertPhone(), request.reason());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Send a reset link", description = "The link of US03; the staff never sees or sets passwords.")
    @ApiResponse(responseCode = "202", description = "The email goes out; audited")
    @ApiResponse(responseCode = "409", description = "The account is not active, or too many links in the last hour")
    @PostMapping("/{userId}/password-reset")
    public ResponseEntity<Void> sendPasswordReset(@Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
                                                  @PathVariable UUID userId,
                                                  @Valid @RequestBody PlatformReasonRequest request) {
        platformUsers.sendPasswordReset(actor, userId, request.reason());
        return ResponseEntity.accepted().build();
    }

    @Operation(summary = "Resend the activation link", description = "Only for an account pending activation.")
    @ApiResponse(responseCode = "202", description = "The email goes out; audited")
    @ApiResponse(responseCode = "409", description = "The account is not pending activation, or too many links")
    @PostMapping("/{userId}/activation")
    public ResponseEntity<Void> resendActivation(@Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
                                                 @PathVariable UUID userId,
                                                 @Valid @RequestBody PlatformReasonRequest request) {
        platformUsers.resendActivation(actor, userId, request.reason());
        return ResponseEntity.accepted().build();
    }

    @Operation(summary = "Create a user (PLATFORM_ADMIN)",
            description = "An ADMINISTRATOR or RESIDENT pending activation: the user gets a link (72 hours) to choose "
                    + "its password.")
    @ApiResponse(responseCode = "201", description = "Created; audited")
    @ApiResponse(responseCode = "409", description = "The email is already registered")
    @PostMapping
    public ResponseEntity<CreatedAccountResponse> create(
            @Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
            @Valid @RequestBody CreatePlatformUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(CreatedAccountResponse.of(platformUsers.createUser(
                actor, request.email(), request.fullName(), request.role(), request.reason())));
    }

    @Operation(summary = "Change the role (PLATFORM_ADMIN)",
            description = "ADMINISTRATOR to RESIDENT or back, for a user without buildings. Its tokens stop working.")
    @ApiResponse(responseCode = "204", description = "Done; audited")
    @ApiResponse(responseCode = "409", description = "The user belongs to a building, has that role or is deleted")
    @PatchMapping("/{userId}/role")
    public ResponseEntity<Void> changeRole(@Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
                                           @PathVariable UUID userId, @Valid @RequestBody ChangeRoleRequest request) {
        PlatformUserController.requireTarget(userId, request.confirmTarget());
        platformUsers.changeRole(actor, userId, request.role(), request.reason());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Anonymize a user (PLATFORM_ADMIN)",
            description = "Deletes its personal data (Ley 29733) and keeps its UUID as the anonymous id, which is all "
                    + "the audit log, payments and alerts hold. Not possible while it administers a building.")
    @ApiResponse(responseCode = "204", description = "Done; audited")
    @ApiResponse(responseCode = "409", description = "It administers a building, is already deleted or is staff")
    @PostMapping("/{userId}/anonymization")
    public ResponseEntity<Void> anonymize(@Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
                                          @PathVariable UUID userId,
                                          @Valid @RequestBody PlatformConfirmedRequest request) {
        PlatformUserController.requireTarget(userId, request.confirmTarget());
        platformUsers.anonymize(actor, userId, request.reason());
        return ResponseEntity.noContent().build();
    }

    private static PlatformUserDirectory.Sort sort(String value) {
        return switch (value) {
            case "createdAt" -> PlatformUserDirectory.Sort.CREATED_AT;
            case "lastLoginAt" -> PlatformUserDirectory.Sort.LAST_LOGIN_AT;
            case "subscription" -> PlatformUserDirectory.Sort.SUBSCRIPTION;
            default -> throw new IllegalArgumentException("sort must be createdAt, lastLoginAt or subscription");
        };
    }

    private static boolean ascending(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "asc" -> true;
            case "desc" -> false;
            default -> throw new IllegalArgumentException("dir must be asc or desc");
        };
    }
}
