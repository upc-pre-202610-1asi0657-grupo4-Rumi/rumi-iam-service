package com.rumi.iam.infrastructure.web;

import com.rumi.iam.application.PlatformActor;
import com.rumi.iam.application.PlatformUserService;
import com.rumi.iam.infrastructure.web.dto.CreateSupportAccountRequest;
import com.rumi.iam.infrastructure.web.dto.CreatedAccountResponse;
import com.rumi.iam.infrastructure.web.dto.SupportAccountResponse;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The PLATFORM_SUPPORT accounts (T10c), managed by a PLATFORM_ADMIN only: list them with their access dates and
 * create them. A support account gets an activation link and stops working at its access date.
 */
@RestController
@RequestMapping("/api/v1/platform/support-accounts")
@Tag(name = "Platform: support accounts", description = "Support accounts of the staff of Rumi (T10)")
@ApiResponse(responseCode = "401", description = "No valid X-User-Id: the request did not come through the gateway")
@ApiResponse(responseCode = "403", description = "Not a PLATFORM_ADMIN")
public class PlatformSupportAccountController {

    private final PlatformUserService platformUsers;

    public PlatformSupportAccountController(PlatformUserService platformUsers) {
        this.platformUsers = platformUsers;
    }

    @Operation(summary = "List the support accounts", description = "With their status and access date, the latest "
            + "access date first.")
    @ApiResponse(responseCode = "200", description = "The support accounts")
    @GetMapping
    public List<SupportAccountResponse> list(@Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor) {
        return platformUsers.supportAccounts(actor).stream().map(SupportAccountResponse::of).toList();
    }

    @Operation(summary = "Create a support account", description = "Pending activation until its owner chooses a "
            + "password with the link; usable until accessExpiresAt (at most 90 days).")
    @ApiResponse(responseCode = "201", description = "Created; audited")
    @ApiResponse(responseCode = "400", description = "Invalid data, no reason, or an access date not within 90 days",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The email is already registered")
    @PostMapping
    public ResponseEntity<CreatedAccountResponse> create(
            @Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
            @Valid @RequestBody CreateSupportAccountRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(CreatedAccountResponse.of(
                platformUsers.createSupportAccount(actor, request.email(), request.fullName(),
                        request.accessExpiresAt(), request.reason())));
    }
}
