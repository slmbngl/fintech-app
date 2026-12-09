package com.fintransfer.dto.request;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Transfer money between two different accounts")
public record TransferRequest(
        @Schema(description = "Account the money is taken from", example = "1") @NotNull Long sourceAccountId,
        @Schema(description = "Account that receives the money", example = "2") @NotNull Long targetAccountId,
        @Schema(example = "75.25") @NotNull
        @DecimalMin(value = "0.01", message = "must be greater than zero")
        @Digits(integer = 17, fraction = 2, message = "must have at most 17 integer and 2 fraction digits")
        BigDecimal amount,
        @Schema(example = "Rent", nullable = true) @Size(max = 255) String description) {
}
