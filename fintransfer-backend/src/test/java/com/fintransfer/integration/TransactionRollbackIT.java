package com.fintransfer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import com.fintransfer.dto.request.DepositRequest;
import com.fintransfer.dto.response.AccountResponse;

import org.junit.jupiter.api.Test;

class TransactionRollbackIT extends AbstractIntegrationTest {

    /**
     * Forces a database error in the MIDDLE of a transfer: the target balance would exceed what NUMERIC(19,2)
     * can store, so the UPDATE of the target account fails while the source has already been debited in the
     * same transaction. Everything - the debit and the PENDING ledger entry - must be rolled back.
     */
    @Test
    void errorWhileTransferring_rollsBackTheDebitAndTheLedgerEntry() {
        AccountResponse source = accountWithBalance("5.00");
        AccountResponse target = accountWithBalance("0");
        transactionService.deposit(
                new DepositRequest(target.id(), new BigDecimal("99999999999999999.00"), "fill to the limit"), null);
        int sourceHistoryBefore = history(source.id()).size();

        assertThatThrownBy(() -> transfer(source.id(), target.id(), "5.00")).isInstanceOf(RuntimeException.class);

        assertThat(balanceOf(source.id())).isEqualByComparingTo("5.00");
        assertThat(balanceOf(target.id())).isEqualByComparingTo("99999999999999999.00");
        assertThat(history(source.id())).hasSize(sourceHistoryBefore);
        assertThat(countTransactions("source_account_id = ?", source.id())).isZero();
        assertThat(countTransactions("status = 'PENDING' AND (source_account_id = ? OR target_account_id = ?)",
                source.id(), target.id())).isZero();
    }

    @Test
    void accountsStillWorkAfterARolledBackTransaction() {
        AccountResponse source = accountWithBalance("5.00");
        AccountResponse target = accountWithBalance("0");
        transactionService.deposit(
                new DepositRequest(target.id(), new BigDecimal("99999999999999999.00"), null), null);
        assertThatThrownBy(() -> transfer(source.id(), target.id(), "5.00")).isInstanceOf(RuntimeException.class);

        // locks were released with the rollback: the source account is fully usable
        withdraw(source.id(), "5.00");

        assertThat(balanceOf(source.id())).isEqualByComparingTo("0.00");
    }
}
