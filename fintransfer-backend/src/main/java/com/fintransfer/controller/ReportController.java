package com.fintransfer.controller;

import java.time.LocalDate;

import com.fintransfer.dto.response.AccountMovementReportResponse;
import com.fintransfer.dto.response.PeriodReportResponse;
import com.fintransfer.dto.response.TransactionSummaryResponse;
import com.fintransfer.enums.ReportPeriod;
import com.fintransfer.exception.ApiErrorResponse;
import com.fintransfer.service.ReportService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
@Tag(name = "Reports", description = "Financial reports (dates are inclusive and interpreted in UTC)")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasRole('MANAGER')")
    @Operation(summary = "Overall summary",
            description = "Total inflow (money entering the system), total outflow (money leaving it), transfer "
                    + "volume, and the number of SUCCESS / FAILED / PENDING transactions. Amounts only count "
                    + "SUCCESS transactions.")
    @ApiResponse(responseCode = "400", description = "'from' is after 'to'",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public TransactionSummaryResponse summary(
            @Parameter(description = "Start date (inclusive)", example = "2026-01-01")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "End date (inclusive)", example = "2026-12-31")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.summary(from, to);
    }

    @GetMapping("/periodic")
    @PreAuthorize("hasRole('MANAGER')")
    @Operation(summary = "Daily, weekly or monthly transaction report",
            description = "Groups transactions by day, week (starting Monday) or month. Each entry has inflow, "
                    + "outflow, transfer volume and status counts. Periods without transactions are omitted.")
    @ApiResponse(responseCode = "400", description = "Invalid period or date range",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public PeriodReportResponse periodic(
            @Parameter(description = "Grouping period", example = "DAILY")
            @RequestParam ReportPeriod period,
            @Parameter(description = "Start date (inclusive)", example = "2026-01-01")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "End date (inclusive)", example = "2026-12-31")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.periodic(period, from, to);
    }

    @GetMapping("/accounts/{accountId}")
    @PreAuthorize("hasRole('MANAGER') or @access.ownsAccount(#accountId)")
    @Operation(summary = "Account movement report",
            description = "Money credited to / debited from the account, success and failure counts, and a "
                    + "breakdown by transaction type, direction (IN / OUT) and status.")
    @ApiResponse(responseCode = "404", description = "Account not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public AccountMovementReportResponse accountMovement(
            @PathVariable Long accountId,
            @Parameter(description = "Start date (inclusive)", example = "2026-01-01")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "End date (inclusive)", example = "2026-12-31")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.accountMovement(accountId, from, to);
    }
}
