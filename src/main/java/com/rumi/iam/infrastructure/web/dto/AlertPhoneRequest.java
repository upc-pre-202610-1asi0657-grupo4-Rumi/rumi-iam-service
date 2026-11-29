package com.rumi.iam.infrastructure.web.dto;

import com.rumi.iam.domain.model.AlertPhone;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "AlertPhoneRequest",
        description = "Mobile number for the SMS of emergency alerts, with the explicit consent of the user")
public record AlertPhoneRequest(
        @Schema(description = "Peruvian mobile number in E.164", example = "+51987654321")
        @NotBlank @Pattern(regexp = "\\+519[0-9]{8}", message = "must be a Peruvian mobile number like +51987654321")
        String phone,
        @Schema(description = "The user accepts to get the SMS of the emergency alerts of its buildings at this "
                + "number; must be true", example = "true")
        @NotNull @AssertTrue(message = "must be true: the SMS need the explicit consent of the user")
        Boolean smsConsent,
        @Schema(description = "Version of the consent text shown to the user", example = AlertPhone.CONSENT_VERSION)
        @NotBlank
        String consentVersion
) {

    /** Never prints the whole number. */
    @Override
    public String toString() {
        return "AlertPhoneRequest[phone=" + AlertPhone.mask(phone) + ", smsConsent=" + smsConsent
                + ", consentVersion=" + consentVersion + "]";
    }
}
