package com.fintransfer.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.enums.TransactionType;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Financial movements of one account. Credited/debited amounts only include SUCCESS transactions.")
public record AccountMovementReportResponse(
        Long accountId,
        String accountNumber,
        BigDecimal currentBalance,
        LocalDate from,
        LocalDate to,
        BigDecimal totalCredited,
        BigDecimal totalDebited,
        BigDecimal netMovement,
        long successCount,
        long failedCount,
        List<Breakdown> breakdown) {

    public record Breakdown(
            TransactionType type,
            @Schema(description = "IN = money entered the account, OUT = money left it", example = "IN")
            String direction,
            TransactionStatus status,
            long count,
            BigDecimal totalAmount) {
    }
}
