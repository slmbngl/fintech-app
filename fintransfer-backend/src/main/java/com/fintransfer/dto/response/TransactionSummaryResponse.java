package com.fintransfer.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Overall totals. Amounts only include SUCCESS transactions.")
public record TransactionSummaryResponse(
        LocalDate from,
        LocalDate to,
        @Schema(description = "Money entering the system (e.g. deposits)") BigDecimal totalInflow,
        @Schema(description = "Money leaving the system (e.g. withdrawals)") BigDecimal totalOutflow,
        BigDecimal netFlow,
        @Schema(description = "Money moved between accounts") BigDecimal totalTransferVolume,
        long successCount,
        long failedCount,
        long pendingCount) {
}
