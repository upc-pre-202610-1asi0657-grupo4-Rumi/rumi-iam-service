package com.rumi.iam.infrastructure.web;

import com.rumi.iam.application.AlertPhoneApplicationService;
import com.rumi.iam.infrastructure.web.dto.AlertPhoneRequest;
import com.rumi.iam.infrastructure.web.dto.AlertPhoneResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * The alert phone of the signed-in user: where it gets the SMS of the emergency alerts of its buildings, only with its
 * explicit consent. The API gateway requires a valid token on {@code /api/v1/users/**} and passes the user id in
 * {@code X-User-Id}. The number is never answered whole.
 */
@RestController
@RequestMapping("/api/v1/users/me/alert-phone")
@Tag(name = "Alert phone", description = "Mobile number for the SMS of emergency alerts, with consent (Ley 29733)")
@ApiResponse(responseCode = "401", description = "The request did not come through the gateway with a valid token",
        content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = @Schema(implementation = ProblemDetail.class)))
public class AlertPhoneController {

    private static final String USER_ID =
            "Id of the signed-in user, set by the API gateway from the token; clients do not send it";

    private final AlertPhoneApplicationService alertPhoneService;

    public AlertPhoneController(AlertPhoneApplicationService alertPhoneService) {
        this.alertPhoneService = alertPhoneService;
    }

    @Operation(
            summary = "Give or change the alert phone, with consent",
            description = "Stores the Peruvian mobile number where the user accepts to get the SMS of the emergency "
                    + "(CRITICAL) alerts of its buildings. smsConsent must be true and consentVersion the version of "
                    + "the consent text the frontend showed (today 'sms-emergencia-v1'). The number is used only for "
                    + "those SMS and is deleted when the consent is withdrawn."
    )
    @ApiResponse(responseCode = "200", description = "The number and the consent were stored",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AlertPhoneResponse.class)))
    @ApiResponse(responseCode = "400", description = "Invalid number, no consent, or an old consent text",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(name = "Without consent", value = """
                            {"type":"about:blank","title":"Bad Request","status":400,\
                            "detail":"Invalid request content.","instance":"/api/v1/users/me/alert-phone",\
                            "errors":{"smsConsent":"must be true: the SMS need the explicit consent of the user"}}""")))
    @Parameter(name = CurrentUserId.HEADER, in = ParameterIn.HEADER, required = true, description = USER_ID,
            example = "7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f")
    @PutMapping
    public AlertPhoneResponse consent(@Parameter(hidden = true) @CurrentUserId UUID userId,
                                      @Valid @RequestBody AlertPhoneRequest request) {
        return AlertPhoneResponse.from(alertPhoneService.consent(userId, request.phone(), request.smsConsent(),
                request.consentVersion()));
    }

    @Operation(summary = "The alert phone of the user, masked")
    @ApiResponse(responseCode = "200", description = "The masked number and its consent",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AlertPhoneResponse.class)))
    @ApiResponse(responseCode = "404", description = "The user has not given an alert phone",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @Parameter(name = CurrentUserId.HEADER, in = ParameterIn.HEADER, required = true, description = USER_ID,
            example = "7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f")
    @GetMapping
    public AlertPhoneResponse find(@Parameter(hidden = true) @CurrentUserId UUID userId) {
        return alertPhoneService.find(userId).map(AlertPhoneResponse::from)
                .orElseThrow(AlertPhoneNotFoundException::new);
    }

    @Operation(summary = "Withdraw the consent", description = "Deletes the number; no more SMS are sent to it. "
            + "Withdrawing when there is no number also answers 204.")
    @ApiResponse(responseCode = "204", description = "The consent was withdrawn and the number deleted")
    @Parameter(name = CurrentUserId.HEADER, in = ParameterIn.HEADER, required = true, description = USER_ID,
            example = "7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f")
    @DeleteMapping
    public ResponseEntity<Void> withdraw(@Parameter(hidden = true) @CurrentUserId UUID userId) {
        alertPhoneService.withdraw(userId);
        return ResponseEntity.noContent().build();
    }
}
