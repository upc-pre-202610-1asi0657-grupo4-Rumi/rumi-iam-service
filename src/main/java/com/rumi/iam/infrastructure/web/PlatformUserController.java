package com.rumi.iam.infrastructure.web;

import com.rumi.iam.application.PlatformAccountService;
import com.rumi.iam.application.PlatformActor;
import com.rumi.iam.infrastructure.web.dto.PlatformConfirmedRequest;
import com.rumi.iam.infrastructure.web.dto.PlatformReasonRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Account actions of the staff of Rumi on a user (T10a): revoke its sessions, suspend it, reactivate it. All are for
 * a PLATFORM_ADMIN (PLATFORM_SUPPORT gets 403, any other role too), need a reason and are audited; the suspension needs
 * an explicit confirmation of the target. The tokens of the user stop working at the gateway at once.
 */
@RestController
@RequestMapping("/api/v1/platform/users/{userId}")
@Tag(name = "Platform: users", description = "Account actions of the staff of Rumi (T10)")
@ApiResponse(responseCode = "204", description = "Done; the action was audited")
@ApiResponse(responseCode = "400", description = "No reason, or no confirmation of the target",
        content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "401", description = "No valid X-User-Id: the request did not come through the gateway")
@ApiResponse(responseCode = "403", description = "Not a PLATFORM_ADMIN")
@ApiResponse(responseCode = "404", description = "No user has that id")
@ApiResponse(responseCode = "409", description = "Not possible in the current state, or on one's own account")
public class PlatformUserController {

    private final PlatformAccountService platformAccounts;

    public PlatformUserController(PlatformAccountService platformAccounts) {
        this.platformAccounts = platformAccounts;
    }

    @Operation(summary = "Revoke the sessions of a user",
            description = "Raises the token version of the user: every token already issued stops working at the "
                    + "gateway and the user signs in again.")
    @PostMapping("/session-revocation")
    public ResponseEntity<Void> revokeSessions(@Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
                                               @PathVariable UUID userId,
                                               @Valid @RequestBody PlatformReasonRequest request) {
        platformAccounts.revokeSessions(actor, userId, request.reason());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Suspend a user",
            description = "The user cannot sign in and its tokens stop working, until it is reactivated. Needs "
                    + "confirm=true and confirmTarget equal to the user id.")
    @PostMapping("/suspension")
    public ResponseEntity<Void> suspend(@Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
                                        @PathVariable UUID userId,
                                        @Valid @RequestBody PlatformConfirmedRequest request) {
        requireTarget(userId, request.confirmTarget());
        platformAccounts.suspend(actor, userId, request.reason());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Reactivate a suspended user")
    @DeleteMapping("/suspension")
    public ResponseEntity<Void> reactivate(@Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
                                           @PathVariable UUID userId,
                                           @Valid @RequestBody PlatformReasonRequest request) {
        platformAccounts.reactivate(actor, userId, request.reason());
        return ResponseEntity.noContent().build();
    }

    /** A destructive action names its target twice: in the path and in confirmTarget (a wrong row cannot go through). */
    static void requireTarget(UUID userId, UUID confirmTarget) {
        if (!userId.equals(confirmTarget)) {
            throw new IllegalArgumentException("confirmTarget must be the id of the user of the path");
        }
    }
}
