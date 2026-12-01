package com.rumi.iam.infrastructure.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

@Schema(name = "PlatformConfirmedRequest",
        description = "A destructive platform action: a reason and an explicit confirmation of the target")
public record PlatformConfirmedRequest(
        @Schema(description = "Reason of the action, 10 to 500 characters, without personal data",
                example = "Repeated abuse reported by the administrator of the building (ticket 1240)")
        @NotBlank @Size(min = 10, max = 500)
        String reason,
        @Schema(description = "Must be true: the action is confirmed", example = "true")
        @NotNull @AssertTrue(message = "must be true to confirm the action")
        Boolean confirm,
        @Schema(description = "Must be the id of the path, so a click on the wrong row cannot go through",
                example = "d4e5f6a7-b8c9-4d0e-9f1a-2b3c4d5e6f70")
        @NotNull
        UUID confirmTarget
) {
}
