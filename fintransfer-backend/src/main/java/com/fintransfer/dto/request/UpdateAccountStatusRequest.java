package com.fintransfer.dto.request;

import com.fintransfer.enums.AccountStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Activate or deactivate an account")
public record UpdateAccountStatusRequest(
        @Schema(example = "INACTIVE") @NotNull AccountStatus status) {
}
