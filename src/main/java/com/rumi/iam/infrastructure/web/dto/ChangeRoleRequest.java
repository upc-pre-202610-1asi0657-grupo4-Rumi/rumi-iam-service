package com.rumi.iam.infrastructure.web.dto;

import com.rumi.iam.domain.model.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** ADMINISTRATOR to RESIDENT or back (T10c); destructive: it needs the confirmation of its target. */
public record ChangeRoleRequest(
        @Schema(example = "RESIDENT") @NotNull Role role,
        @Schema(description = "Why (10 to 500 characters, no personal data)",
                example = "Alta solicitada por la administradora del edificio (ticket 1290)")
        @NotBlank @Size(min = 10, max = 500) String reason,
        @Schema(description = "Must be true", example = "true") @NotNull @AssertTrue Boolean confirm,
        @Schema(description = "Must be the id of the user of the path") @NotNull UUID confirmTarget
) {
}
