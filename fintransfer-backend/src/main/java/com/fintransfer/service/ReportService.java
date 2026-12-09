package com.fintransfer.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.fintransfer.dto.response.AccountMovementReportResponse;
import com.fintransfer.dto.response.PeriodReportResponse;
import com.fintransfer.dto.response.TransactionSummaryResponse;
import com.fintransfer.entity.Account;
import com.fintransfer.enums.ReportPeriod;
import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.exception.ResourceNotFoundException;
import com.fintransfer.repository.AccountRepository;
import com.fintransfer.repository.ReportRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ReportService {

    private final ReportRepository reportRepository;
    private final AccountRepository accountRepository;

    public ReportService(ReportRepository reportRepository, AccountRepository accountRepository) {
        this.reportRepository = reportRepository;
        this.accountRepository = accountRepository;
    }

    /** Total inflow / outflow and success / failure counts, optionally limited to a date range. */
    public TransactionSummaryResponse summary(LocalDate from, LocalDate to) {
        DateRange range = DateRange.of(from, to);
        ReportRepository.Totals totals = reportRepository.summary(range.from(), range.toExclusive());
        return new TransactionSummaryResponse(from, to, totals.inflow(), totals.outflow(),
                totals.inflow().subtract(totals.outflow()), totals.transferVolume(),
                totals.successCount(), totals.failedCount(), totals.pendingCount());
    }

    /** Daily, weekly or monthly report. Periods without any transaction are not listed. */
    public PeriodReportResponse periodic(ReportPeriod period, LocalDate from, LocalDate to) {
        DateRange range = DateRange.of(from, to);
        List<PeriodReportResponse.Entry> entries = reportRepository
                .periodic(period, range.from(), range.toExclusive()).stream()
                .map(row -> new PeriodReportResponse.Entry(
                        LocalDate.parse(row.periodStart()),
                        row.totals().inflow(),
                        row.totals().outflow(),
                        row.totals().transferVolume(),
                        row.totals().successCount(),
                        row.totals().failedCount(),
                        row.totals().pendingCount()))
                .toList();
        return new PeriodReportResponse(period, from, to, entries);
    }

    public AccountMovementReportResponse accountMovement(Long accountId, LocalDate from, LocalDate to) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> ResourceNotFoundException.account(accountId));
        DateRange range = DateRange.of(from, to);
        List<ReportRepository.MovementRow> rows =
                reportRepository.accountMovement(accountId, range.from(), range.toExclusive());

        BigDecimal credited = sumSuccess(rows, "IN");
        BigDecimal debited = sumSuccess(rows, "OUT");
        long successCount = rows.stream().filter(r -> r.status() == TransactionStatus.SUCCESS)
                .mapToLong(ReportRepository.MovementRow::count).sum();
        long failedCount = rows.stream().filter(r -> r.status() == TransactionStatus.FAILED)
                .mapToLong(ReportRepository.MovementRow::count).sum();

        List<AccountMovementReportResponse.Breakdown> breakdown = rows.stream()
                .map(r -> new AccountMovementReportResponse.Breakdown(
                        r.type(), r.direction(), r.status(), r.count(), r.totalAmount()))
                .toList();

        return new AccountMovementReportResponse(account.getId(), account.getAccountNumber(), account.getBalance(),
                from, to, credited, debited, credited.subtract(debited), successCount, failedCount, breakdown);
    }

    private static BigDecimal sumSuccess(List<ReportRepository.MovementRow> rows, String direction) {
        return rows.stream()
                .filter(r -> r.status() == TransactionStatus.SUCCESS && r.direction().equals(direction))
                .map(ReportRepository.MovementRow::totalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
