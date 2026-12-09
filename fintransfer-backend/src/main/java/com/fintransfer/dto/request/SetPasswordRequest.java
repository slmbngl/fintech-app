package com.fintransfer.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Creates or resets the login password of a customer")
public record SetPasswordRequest(
        @Schema(example = "YeniSifre123") @NotBlank @Size(min = 8, max = 72) String password) {
}
