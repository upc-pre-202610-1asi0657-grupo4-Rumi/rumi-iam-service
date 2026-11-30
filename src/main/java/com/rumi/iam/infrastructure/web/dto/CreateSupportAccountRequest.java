package com.rumi.iam.infrastructure.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** A PLATFORM_SUPPORT account created by a PLATFORM_ADMIN (T10c), usable until accessExpiresAt (at most 90 days). */
public record CreateSupportAccountRequest(
        @Schema(example = "soporte.lucia@rumi.pe") @NotBlank @Size(max = 254) String email,
        @Schema(example = "Lucia Paredes") @NotBlank @Size(max = 100) String fullName,
        @Schema(description = "End of the access: in the future, at most 90 days away", example = "2027-02-27T05:00:00Z")
        @NotNull Instant accessExpiresAt,
        @Schema(description = "Why (10 to 500 characters, no personal data)",
                example = "Alta solicitada por la administradora del edificio (ticket 1290)")
        @NotBlank @Size(min = 10, max = 500) String reason
) {
}
