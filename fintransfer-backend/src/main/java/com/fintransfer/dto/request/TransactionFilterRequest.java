package com.fintransfer.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.enums.TransactionType;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.format.annotation.DateTimeFormat;

/** Optional filters of the transaction history. Dates are inclusive and interpreted in UTC. */
public record TransactionFilterRequest(
        @Schema(description = "Start date (inclusive), ISO format", example = "2026-01-01")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @Schema(description = "End date (inclusive), ISO format", example = "2026-12-31")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        @Schema(description = "Transaction type") TransactionType type,
        @Schema(description = "Transaction status") TransactionStatus status,
        @Schema(description = "Minimum amount (inclusive)", example = "10.00") BigDecimal minAmount,
        @Schema(description = "Maximum amount (inclusive)", example = "1000.00") BigDecimal maxAmount) {

    public static TransactionFilterRequest none() {
        return new TransactionFilterRequest(null, null, null, null, null, null);
    }
}
