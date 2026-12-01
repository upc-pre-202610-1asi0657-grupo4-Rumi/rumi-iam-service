package com.rumi.iam.infrastructure.web;

import com.rumi.iam.application.PlatformActor;
import com.rumi.iam.application.PlatformCommunicationService;
import com.rumi.iam.application.PlatformEmailReceipt;
import com.rumi.iam.application.SendPlatformEmailCommand;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.infrastructure.web.dto.PlatformEmailResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;

/**
 * Emails of the platform (T10e-a): a PLATFORM_ADMIN writes to one user or to every active user of a role, with an
 * optional PDF. PLATFORM_SUPPORT gets 403 (also at the gateway). The send is audited, never logged with its content.
 */
@RestController
@RequestMapping("/api/v1/platform/communications")
@Tag(name = "Platform: communications", description = "Emails of the staff of Rumi to users (T10e)")
public class PlatformCommunicationController {

    private final PlatformCommunicationService communications;

    public PlatformCommunicationController(PlatformCommunicationService communications) {
        this.communications = communications;
    }

    @Operation(summary = "Send an email to a user or to a role",
            description = "multipart/form-data with subject, body (plain text), reason (10 to 500 characters), "
                    + "exactly one of userId (an active user) or role (ADMINISTRATOR or RESIDENT: every active user "
                    + "of that role, at most 200) and an optional attachment: one PDF of up to 5 MB. Only a "
                    + "PLATFORM_ADMIN sends. One audit entry per recipient keeps the id of the send, the number of "
                    + "recipients and the size of the PDF, never the subject, the body or the file. The emails leave "
                    + "through the configured provider (Mailpit in local, Amazon SES in the cloud).")
    @ApiResponse(responseCode = "202", description = "Accepted and audited; the emails are on their way",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = PlatformEmailResponse.class)))
    @ApiResponse(responseCode = "400", description = "A field is missing or too long, the reason is too short, both "
            + "or none of userId and role, or the attachment is not a PDF or has more than 5 MB",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "No valid X-User-Id: the request did not come through the gateway")
    @ApiResponse(responseCode = "403", description = "Not a PLATFORM_ADMIN")
    @ApiResponse(responseCode = "404", description = "No user has that id")
    @ApiResponse(responseCode = "409", description = "The user is not active, or no active user has the role")
    @ApiResponse(responseCode = "413", description = "The request is larger than 6 MB")
    @PostMapping(path = "/email", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PlatformEmailResponse sendEmail(
            @Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
            @Parameter(description = "The user that receives the email") @RequestParam(required = false) UUID userId,
            @Parameter(description = "Every active user of this role receives the email")
            @RequestParam(required = false) Role role,
            @RequestParam String subject,
            @RequestParam String body,
            @RequestParam String reason,
            @Parameter(description = "One PDF of up to 5 MB")
            @RequestPart(required = false) MultipartFile attachment
    ) {
        PlatformEmailReceipt receipt = communications.sendEmail(actor, new SendPlatformEmailCommand(userId, role,
                subject, body, reason, upload(attachment)));
        return new PlatformEmailResponse(receipt.messageId(), receipt.recipients());
    }

    private static SendPlatformEmailCommand.Upload upload(MultipartFile attachment) {
        if (attachment == null || attachment.isEmpty()) {
            return null;
        }
        try {
            return new SendPlatformEmailCommand.Upload(attachment.getOriginalFilename(), attachment.getContentType(),
                    attachment.getBytes());
        } catch (IOException unreadable) {
            throw new UncheckedIOException("The attachment could not be read", unreadable);
        }
    }
}
