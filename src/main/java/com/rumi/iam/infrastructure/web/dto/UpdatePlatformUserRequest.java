package com.rumi.iam.infrastructure.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A correction of the staff of Rumi (T10c): the name, and/or removing the alert phone on the request of the user. A new
 * phone is never set here: it needs the consent of its owner.
 */
public record UpdatePlatformUserRequest(
        @Schema(description = "New full name; omit to keep it", example = "Ana Maria Torres") @Size(min = 1, max = 100)
        String fullName,
        @Schema(description = "true deletes the alert phone and its consent", example = "false") Boolean removeAlertPhone,
        @Schema(description = "Why (10 to 500 characters, no personal data)",
                example = "Alta solicitada por la administradora del edificio (ticket 1290)")
        @NotBlank @Size(min = 10, max = 500) String reason
) {

    public boolean removesAlertPhone() {
        return Boolean.TRUE.equals(removeAlertPhone);
    }
}
