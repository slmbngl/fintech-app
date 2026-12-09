package com.fintransfer.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.enums.TransactionType;

import io.swagger.v3.oas.annotations.media.Schema;

public record TransactionResponse(
        Long id,
        @Schema(example = "TXN-20260115-3F9A1C7B2D4E") String reference,
        TransactionType type,
        TransactionStatus status,
        BigDecimal amount,
        @Schema(description = "Null for deposits") Long sourceAccountId,
        @Schema(description = "Null for withdrawals") Long targetAccountId,
        BigDecimal sourceBalanceAfter,
        BigDecimal targetBalanceAfter,
        @Schema(description = "For REVERSAL entries: id of the reversed transaction") Long reversalOfId,
        String idempotencyKey,
        String description,
        @Schema(description = "Set when status is FAILED", example = "INSUFFICIENT_BALANCE") String failureCode,
        String failureReason,
        Instant createdAt,
        Instant completedAt) {
}
