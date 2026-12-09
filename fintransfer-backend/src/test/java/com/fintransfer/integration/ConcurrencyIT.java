package com.fintransfer.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.fintransfer.dto.request.DepositRequest;
import com.fintransfer.dto.request.WithdrawRequest;
import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.exception.InsufficientBalanceException;
import com.fintransfer.service.TransactionResult;

import org.junit.jupiter.api.Test;

/**
 * Proves the locking strategy with real concurrent database transactions. A failing task would surface as an
 * ExecutionException (e.g. a deadlock, a lock timeout or an unexpected overdraft).
 */
class ConcurrencyIT extends AbstractIntegrationTest {

    private static final int THREADS = 16;

    @FunctionalInterface
    private interface IndexedTask<T> {
        T run(int index) throws Exception;
    }

    /** Runs {@code tasks} copies of the task on {@value #THREADS} threads, released at the same instant. */
    private <T> List<T> runConcurrently(int tasks, IndexedTask<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < tasks; i++) {
                final int index = i;
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.run(index);
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(90, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    /** Balance recomputed from the SUCCESS ledger entries: must always equal the stored balance. */
    private BigDecimal ledgerBalance(Long accountId) {
        BigDecimal credited = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE target_account_id = ? AND status = 'SUCCESS'",
                BigDecimal.class, accountId);
        BigDecimal debited = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE source_account_id = ? AND status = 'SUCCESS'",
                BigDecimal.class, accountId);
        return credited.subtract(debited);
    }

    private void assertLedgerMatchesBalance(AccountResponse... accounts) {
        for (AccountResponse account : accounts) {
            assertThat(balanceOf(account.id()))
                    .as("stored balance of account %d must equal its ledger", account.id())
                    .isEqualByComparingTo(ledgerBalance(account.id()));
        }
    }

    @Test
    void concurrentWithdrawals_neverOverdrawTheAccount() throws Exception {
        AccountResponse account = accountWithBalance("100.00");

        List<Boolean> outcomes = runConcurrently(40, i -> {
            try {
                transactionService.withdraw(new WithdrawRequest(account.id(), new BigDecimal("10.00"), null), null);
                return true;
            } catch (InsufficientBalanceException ex) {
                return false;
            }
        });

        long succeeded = outcomes.stream().filter(Boolean::booleanValue).count();
        assertThat(succeeded).isEqualTo(10);
        assertThat(balanceOf(account.id())).isEqualByComparingTo("0.00");
        assertThat(countTransactions("source_account_id = ? AND status = 'SUCCESS'", account.id())).isEqualTo(10);
        assertThat(countTransactions("source_account_id = ? AND status = 'FAILED'", account.id())).isEqualTo(30);
        assertLedgerMatchesBalance(account);
    }

    @Test
    void concurrentTransfersFromOneAccount_neverOverdrawIt_andConserveMoney() throws Exception {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse targetA = accountWithBalance("0");
        AccountResponse targetB = accountWithBalance("0");

        List<Boolean> outcomes = runConcurrently(30, i -> {
            Long target = i % 2 == 0 ? targetA.id() : targetB.id();
            try {
                transfer(source.id(), target, "10.00");
                return true;
            } catch (InsufficientBalanceException ex) {
                return false;
            }
        });

        assertThat(outcomes.stream().filter(Boolean::booleanValue).count()).isEqualTo(10);
        assertThat(balanceOf(source.id())).isEqualByComparingTo("0.00");
        assertThat(balanceOf(targetA.id()).add(balanceOf(targetB.id()))).isEqualByComparingTo("100.00");
        assertLedgerMatchesBalance(source, targetA, targetB);
    }

    @Test
    void concurrentTransfersInOppositeDirections_doNotDeadlock() throws Exception {
        AccountResponse a = accountWithBalance("1000.00");
        AccountResponse b = accountWithBalance("1000.00");

        // Even indexes move A -> B, odd indexes B -> A: the classic lock-order deadlock scenario.
        List<TransactionResult> results = runConcurrently(60, i -> i % 2 == 0
                ? transfer(a.id(), b.id(), "10.00")
                : transfer(b.id(), a.id(), "10.00"));

        assertThat(results).hasSize(60).allSatisfy(result -> assertThat(result.replayed()).isFalse());
        // 30 transfers each way of the same amount: balances are back where they started
        assertThat(balanceOf(a.id())).isEqualByComparingTo("1000.00");
        assertThat(balanceOf(b.id())).isEqualByComparingTo("1000.00");
        assertLedgerMatchesBalance(a, b);
    }

    @Test
    void concurrentMixOfOperations_keepsEveryBalanceConsistentWithTheLedger() throws Exception {
        AccountResponse a = accountWithBalance("500.00");
        AccountResponse b = accountWithBalance("500.00");

        runConcurrently(60, i -> switch (i % 3) {
            case 0 -> transactionService.deposit(new DepositRequest(a.id(), new BigDecimal("7.00"), null), null);
            case 1 -> transactionService.withdraw(new WithdrawRequest(b.id(), new BigDecimal("3.00"), null), null);
            default -> transfer(a.id(), b.id(), "5.00");
        });

        // 20 deposits of 7 on A, 20 withdrawals of 3 from B, 20 transfers of 5 from A to B
        assertThat(balanceOf(a.id())).isEqualByComparingTo("540.00");   // 500 + 140 - 100
        assertThat(balanceOf(b.id())).isEqualByComparingTo("540.00");   // 500 - 60 + 100
        assertLedgerMatchesBalance(a, b);
    }

    @Test
    void identicalConcurrentTransfersWithTheSameKey_moveMoneyExactlyOnce() throws Exception {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse target = accountWithBalance("0");
        String key = UUID.randomUUID().toString();

        List<TransactionResult> results = runConcurrently(12, i -> transfer(source.id(), target.id(), "30.00", key));

        assertThat(results.stream().map(r -> r.transaction().reference()).distinct()).hasSize(1);
        assertThat(results.stream().filter(r -> !r.replayed()).count()).isEqualTo(1);
        assertThat(balanceOf(source.id())).isEqualByComparingTo("70.00");
        assertThat(balanceOf(target.id())).isEqualByComparingTo("30.00");
        assertThat(countTransactions("idempotency_key = ?", key)).isEqualTo(1);
        assertLedgerMatchesBalance(source, target);
    }
}
