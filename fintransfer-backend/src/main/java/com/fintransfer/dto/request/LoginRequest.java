package com.fintransfer.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "Login credentials")
public record LoginRequest(
        @Schema(example = "manager@fintransfer.local") @NotBlank String email,
        @Schema(example = "Manager123!") @NotBlank String password) {
}
