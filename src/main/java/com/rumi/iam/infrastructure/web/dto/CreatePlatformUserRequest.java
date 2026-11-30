package com.rumi.iam.infrastructure.web.dto;

import com.rumi.iam.domain.model.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A user created by a PLATFORM_ADMIN (T10c); it chooses its password with the activation link. */
public record CreatePlatformUserRequest(
        @Schema(example = "carla.rojas@rumi.pe") @NotBlank @Size(max = 254) String email,
        @Schema(example = "Carla Rojas") @NotBlank @Size(max = 100) String fullName,
        @Schema(description = "ADMINISTRATOR or RESIDENT", example = "ADMINISTRATOR") @NotNull Role role,
        @Schema(description = "Why (10 to 500 characters, no personal data)",
                example = "Alta solicitada por la administradora del edificio (ticket 1290)")
        @NotBlank @Size(min = 10, max = 500) String reason
) {
}
