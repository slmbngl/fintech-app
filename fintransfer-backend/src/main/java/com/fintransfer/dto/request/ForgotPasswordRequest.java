package com.fintransfer.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Asks for a password reset link")
public record ForgotPasswordRequest(
        @Schema(example = "customer@example.com") @NotBlank @Size(max = 255) String email) {
}