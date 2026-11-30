package com.rumi.iam.infrastructure.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "PlatformReasonRequest", description = "Why the staff of Rumi does this; it goes to the audit log")
public record PlatformReasonRequest(
        @Schema(description = "Reason of the action, 10 to 500 characters, without personal data",
                example = "The user reported a lost phone; sessions closed at their request (ticket 1234)")
        @NotBlank @Size(min = 10, max = 500)
        String reason
) {
}
