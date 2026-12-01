package com.rumi.iam.infrastructure.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(name = "PlatformEmailResponse", description = "The email of the platform was accepted and audited")
public record PlatformEmailResponse(
        @Schema(description = "Id of the send, also in the audit entries", example = "5b0e7c2a-1d3f-4a6b-8c9d-0e1f2a3b4c5d")
        UUID messageId,
        @Schema(description = "How many users will get the email", example = "1")
        int recipients
) {
}
