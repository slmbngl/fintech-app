package com.fintransfer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;

import com.fintransfer.dto.response.AccountMovementReportResponse;
import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.PeriodReportResponse;
import com.fintransfer.dto.response.TransactionSummaryResponse;
import com.fintransfer.enums.ReportPeriod;
import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.enums.TransactionType;
import com.fintransfer.exception.InsufficientBalanceException;
import com.fintransfer.exception.InvalidRequestException;
import com.fintransfer.exception.ResourceNotFoundException;

import org.junit.jupiter.api.Test;

class ReportIT extends AbstractIntegrationTest {

    private static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    @Test
    void summary_reflectsInflowOutflowTransfersAndCounts() {
        LocalDate today = today();
        TransactionSummaryResponse before = reportService.summary(today, today);

        AccountResponse a = accountWithBalance("0");
        AccountResponse b = accountWithBalance("0");
        deposit(a.id(), "100.00");                                          // inflow  +100
        withdraw(a.id(), "40.00");                                          // outflow +40
        transfer(a.id(), b.id(), "10.00");                                  // transfer volume +10
        assertThatThrownBy(() -> withdraw(a.id(), "1000.00"))               // failed, no amount counted
                .isInstanceOf(InsufficientBalanceException.class);

        TransactionSummaryResponse after = reportService.summary(today, today);

        assertThat(after.totalInflow().subtract(before.totalInflow())).isEqualByComparingTo("100.00");
        assertThat(after.totalOutflow().subtract(before.totalOutflow())).isEqualByComparingTo("40.00");
        assertThat(after.totalTransferVolume().subtract(before.totalTransferVolume())).isEqualByComparingTo("10.00");
        assertThat(after.netFlow().subtract(before.netFlow())).isEqualByComparingTo("60.00");
        assertThat(after.successCount() - before.successCount()).isEqualTo(3);
        assertThat(after.failedCount() - before.failedCount()).isEqualTo(1);
        assertThat(after.pendingCount()).isEqualTo(before.pendingCount());
    }

    @Test
    void summary_withoutDates_coversEverything() {
        accountWithBalance("10.00");

        TransactionSummaryResponse all = reportService.summary(null, null);
        TransactionSummaryResponse todayOnly = reportService.summary(today(), today());

        assertThat(all.successCount()).isGreaterThanOrEqualTo(todayOnly.successCount());
        assertThat(all.totalInflow()).isGreaterThanOrEqualTo(todayOnly.totalInflow());
        assertThat(all.totalInflow()).isGreaterThanOrEqualTo(new BigDecimal("10.00"));
    }

    @Test
    void summary_ofAFutureRange_isEmpty() {
        TransactionSummaryResponse future = reportService.summary(today().plusDays(10), today().plusDays(20));

        assertThat(future.successCount()).isZero();
        assertThat(future.failedCount()).isZero();
        assertThat(future.totalInflow()).isEqualByComparingTo("0");
        assertThat(future.totalOutflow()).isEqualByComparingTo("0");
    }

    @Test
    void summary_withFromAfterTo_isRejected() {
        assertThatThrownBy(() -> reportService.summary(today().plusDays(1), today()))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void dailyReport_hasOneEntryForToday() {
        accountWithBalance("10.00");
        LocalDate today = today();

        PeriodReportResponse report = reportService.periodic(ReportPeriod.DAILY, today, today);

        assertThat(report.period()).isEqualTo(ReportPeriod.DAILY);
        assertThat(report.entries()).singleElement().satisfies(entry -> {
            assertThat(entry.periodStart()).isEqualTo(today);
            assertThat(entry.successCount()).isGreaterThanOrEqualTo(1);
            assertThat(entry.totalInflow()).isGreaterThanOrEqualTo(new BigDecimal("10.00"));
        });
    }

    @Test
    void weeklyReport_groupsByMondayOfTheWeek() {
        accountWithBalance("10.00");
        LocalDate today = today();

        PeriodReportResponse report = reportService.periodic(ReportPeriod.WEEKLY, today, today);

        assertThat(report.entries()).singleElement().satisfies(entry -> {
            assertThat(entry.periodStart()).isEqualTo(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)));
            assertThat(entry.periodStart().getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
        });
    }

    @Test
    void monthlyReport_groupsByFirstDayOfTheMonth() {
        accountWithBalance("10.00");
        LocalDate today = today();

        PeriodReportResponse report = reportService.periodic(ReportPeriod.MONTHLY, today, today);

        assertThat(report.entries()).singleElement()
                .satisfies(entry -> assertThat(entry.periodStart()).isEqualTo(today.withDayOfMonth(1)));
    }

    @Test
    void periodicReport_ofARangeWithoutTransactions_isEmpty() {
        PeriodReportResponse report = reportService.periodic(
                ReportPeriod.DAILY, today().plusDays(10), today().plusDays(20));

        assertThat(report.entries()).isEmpty();
    }

    @Test
    void periodicReport_withFromAfterTo_isRejected() {
        assertThatThrownBy(() -> reportService.periodic(ReportPeriod.DAILY, today().plusDays(1), today()))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void accountMovementReport_totalsCreditsAndDebits() {
        AccountResponse x = accountWithBalance("0");
        AccountResponse y = accountWithBalance("0");
        deposit(x.id(), "100.00");                                           // IN   100
        withdraw(x.id(), "30.00");                                           // OUT   30
        transfer(x.id(), y.id(), "20.00");                                   // OUT   20
        assertThatThrownBy(() -> withdraw(x.id(), "1000.00"))                // FAILED
                .isInstanceOf(InsufficientBalanceException.class);

        AccountMovementReportResponse report = reportService.accountMovement(x.id(), today(), today());

        assertThat(report.accountId()).isEqualTo(x.id());
        assertThat(report.accountNumber()).isEqualTo(x.accountNumber());
        assertThat(report.currentBalance()).isEqualByComparingTo("50.00");
        assertThat(report.totalCredited()).isEqualByComparingTo("100.00");
        assertThat(report.totalDebited()).isEqualByComparingTo("50.00");
        assertThat(report.netMovement()).isEqualByComparingTo("50.00");
        assertThat(report.successCount()).isEqualTo(3);
        assertThat(report.failedCount()).isEqualTo(1);
        assertThat(report.breakdown()).anySatisfy(row -> {
            assertThat(row.type()).isEqualTo(TransactionType.TRANSFER);
            assertThat(row.direction()).isEqualTo("OUT");
            assertThat(row.status()).isEqualTo(TransactionStatus.SUCCESS);
            assertThat(row.count()).isEqualTo(1);
            assertThat(row.totalAmount()).isEqualByComparingTo("20.00");
        });
        assertThat(report.breakdown()).anySatisfy(row -> {
            assertThat(row.type()).isEqualTo(TransactionType.WITHDRAWAL);
            assertThat(row.status()).isEqualTo(TransactionStatus.FAILED);
            assertThat(row.totalAmount()).isEqualByComparingTo("1000.00");
        });

        AccountMovementReportResponse receiver = reportService.accountMovement(y.id(), null, null);
        assertThat(receiver.totalCredited()).isEqualByComparingTo("20.00");
        assertThat(receiver.totalDebited()).isEqualByComparingTo("0");
        assertThat(receiver.currentBalance()).isEqualByComparingTo("20.00");
    }

    @Test
    void accountMovementReport_respectsTheDateRange() {
        AccountResponse x = accountWithBalance("100.00");

        AccountMovementReportResponse future = reportService.accountMovement(
                x.id(), today().plusDays(1), today().plusDays(5));

        assertThat(future.totalCredited()).isEqualByComparingTo("0");
        assertThat(future.successCount()).isZero();
        assertThat(future.breakdown()).isEmpty();
        assertThat(future.currentBalance()).isEqualByComparingTo("100.00");
    }

    @Test
    void accountMovementReport_ofUnknownAccount_isNotFound() {
        assertThatThrownBy(() -> reportService.accountMovement(-1L, null, null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void reversalsShowUpInTheReports() {
        AccountResponse x = accountWithBalance("100.00");
        Long withdrawalId = withdraw(x.id(), "40.00").id();
        transactionService.reverse(withdrawalId, null, null);

        AccountMovementReportResponse report = reportService.accountMovement(x.id(), null, null);

        assertThat(report.totalCredited()).isEqualByComparingTo("140.00");   // 100 seed + 40 reversal
        assertThat(report.totalDebited()).isEqualByComparingTo("40.00");
        assertThat(report.currentBalance()).isEqualByComparingTo("100.00");
    }
}
