package com.fintransfer.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.fintransfer.enums.ReportPeriod;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Transactions grouped by day, week (starting Monday) or month, in UTC")
public record PeriodReportResponse(
        ReportPeriod period,
        LocalDate from,
        LocalDate to,
        List<Entry> entries) {

    public record Entry(
            @Schema(description = "First day of the period", example = "2026-01-15") LocalDate periodStart,
            BigDecimal totalInflow,
            BigDecimal totalOutflow,
            BigDecimal totalTransferVolume,
            long successCount,
            long failedCount,
            long pendingCount) {
    }
}
