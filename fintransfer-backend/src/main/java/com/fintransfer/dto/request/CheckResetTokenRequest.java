package com.fintransfer.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Asks whether a reset link is still usable and what it needs")
public record CheckResetTokenRequest(@NotBlank @Size(max = 200) String token) {
}