package com.rumi.iam.infrastructure.web.dto;

import com.rumi.iam.domain.model.AlertPhone;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(name = "AlertPhoneResponse", description = "The alert phone of the user, masked, and its consent")
public record AlertPhoneResponse(
        @Schema(description = "The number with all but the country code and the last three digits hidden",
                example = "+51******321")
        String maskedPhone,
        @Schema(description = "Version of the consent text the user accepted", example = AlertPhone.CONSENT_VERSION)
        String consentVersion,
        @Schema(description = "When the user consented", example = "2026-11-29T15:00:00Z")
        Instant consentedAt
) {

    public static AlertPhoneResponse from(AlertPhone alertPhone) {
        return new AlertPhoneResponse(alertPhone.maskedPhone(), alertPhone.getConsentVersion(),
                alertPhone.getConsentedAt());
    }
}
