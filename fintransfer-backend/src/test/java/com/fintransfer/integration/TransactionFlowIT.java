package com.fintransfer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.enums.AccountStatus;
import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.enums.TransactionType;
import com.fintransfer.exception.AccountInactiveException;
import com.fintransfer.exception.InsufficientBalanceException;
import com.fintransfer.exception.InvalidAmountException;
import com.fintransfer.exception.ResourceNotFoundException;
import com.fintransfer.exception.SameAccountTransferException;
import com.fintransfer.exception.TransactionNotReversibleException;
import com.fintransfer.service.TransactionResult;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;

class TransactionFlowIT extends AbstractIntegrationTest {

    private List<TransactionResponse> failedOf(Long accountId) {
        return history(accountId).stream().filter(t -> t.status() == TransactionStatus.FAILED).toList();
    }

    // ------------------------------------------------------------------ deposit / withdraw

    @Test
    void deposit_increasesBalance_andIsStoredWithReferenceAndStatus() {
        AccountResponse account = accountWithBalance("0");

        TransactionResponse tx = deposit(account.id(), "250.50");

        assertThat(balanceOf(account.id())).isEqualByComparingTo("250.50");
        assertThat(tx.status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(tx.type()).isEqualTo(TransactionType.DEPOSIT);
        assertThat(tx.reference()).startsWith("TXN-");
        assertThat(tx.targetBalanceAfter()).isEqualByComparingTo("250.50");
        assertThat(queryService.getByReference(tx.reference()).id()).isEqualTo(tx.id());
        assertThat(queryService.getById(tx.id()).amount()).isEqualByComparingTo("250.50");
    }

    @Test
    void everyTransactionGetsADifferentReference() {
        AccountResponse account = accountWithBalance("0");

        TransactionResponse first = deposit(account.id(), "1.00");
        TransactionResponse second = deposit(account.id(), "1.00");

        assertThat(first.reference()).isNotEqualTo(second.reference());
    }

    @Test
    void withdraw_withSufficientBalance_decreasesBalance() {
        AccountResponse account = accountWithBalance("100.00");

        TransactionResponse tx = withdraw(account.id(), "30.25");

        assertThat(balanceOf(account.id())).isEqualByComparingTo("69.75");
        assertThat(tx.status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(tx.sourceBalanceAfter()).isEqualByComparingTo("69.75");
    }

    @Test
    void withdraw_theWholeBalance_leavesExactlyZero() {
        AccountResponse account = accountWithBalance("100.00");

        withdraw(account.id(), "100.00");

        assertThat(balanceOf(account.id())).isEqualByComparingTo("0.00");
    }

    @Test
    void withdraw_withInsufficientBalance_isRejected_recordedAsFailed_andLeavesBalanceUntouched() {
        AccountResponse account = accountWithBalance("40.00");

        assertThatThrownBy(() -> withdraw(account.id(), "50.00")).isInstanceOf(InsufficientBalanceException.class);

        assertThat(balanceOf(account.id())).isEqualByComparingTo("40.00");
        assertThat(failedOf(account.id())).singleElement().satisfies(failed -> {
            assertThat(failed.type()).isEqualTo(TransactionType.WITHDRAWAL);
            assertThat(failed.amount()).isEqualByComparingTo("50.00");
            assertThat(failed.failureCode()).isEqualTo("INSUFFICIENT_BALANCE");
            assertThat(failed.failureReason()).contains("Insufficient balance");
            assertThat(failed.reference()).startsWith("TXN-");
            assertThat(failed.sourceBalanceAfter()).isNull();
        });
    }

    @Test
    void invalidAmounts_areRejectedAndNothingIsStored() {
        AccountResponse account = accountWithBalance("10.00");
        long before = history(account.id()).size();

        assertThatThrownBy(() -> deposit(account.id(), "0")).isInstanceOf(InvalidAmountException.class);
        assertThatThrownBy(() -> deposit(account.id(), "-1.00")).isInstanceOf(InvalidAmountException.class);
        assertThatThrownBy(() -> withdraw(account.id(), "0.00")).isInstanceOf(InvalidAmountException.class);
        assertThatThrownBy(() -> deposit(account.id(), "1.005")).isInstanceOf(InvalidAmountException.class);

        assertThat(history(account.id())).hasSize((int) before);
        assertThat(balanceOf(account.id())).isEqualByComparingTo("10.00");
    }

    @Test
    void operationOnUnknownAccount_isNotFound() {
        assertThatThrownBy(() -> deposit(-1L, "10.00")).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> withdraw(-1L, "10.00")).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void inactiveAccount_rejectsDepositAndWithdrawal_andFailuresAreRecorded() {
        AccountResponse account = accountWithBalance("100.00");
        accountService.updateStatus(account.id(), AccountStatus.INACTIVE);

        assertThatThrownBy(() -> deposit(account.id(), "10.00")).isInstanceOf(AccountInactiveException.class);
        assertThatThrownBy(() -> withdraw(account.id(), "10.00")).isInstanceOf(AccountInactiveException.class);

        assertThat(balanceOf(account.id())).isEqualByComparingTo("100.00");
        assertThat(failedOf(account.id())).hasSize(2)
                .allSatisfy(failed -> assertThat(failed.failureCode()).isEqualTo("ACCOUNT_INACTIVE"));
    }

    @Test
    void reactivatedAccount_acceptsOperationsAgain() {
        AccountResponse account = accountWithBalance("100.00");
        accountService.updateStatus(account.id(), AccountStatus.INACTIVE);
        accountService.updateStatus(account.id(), AccountStatus.ACTIVE);

        withdraw(account.id(), "10.00");

        assertThat(balanceOf(account.id())).isEqualByComparingTo("90.00");
    }

    // ------------------------------------------------------------------ transfer

    @Test
    void transfer_movesMoney_updatesBothBalances_andStoresOneRecord() {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse target = accountWithBalance("20.00");

        TransactionResult result = transfer(source.id(), target.id(), "30.00");

        assertThat(result.replayed()).isFalse();
        assertThat(balanceOf(source.id())).isEqualByComparingTo("70.00");
        assertThat(balanceOf(target.id())).isEqualByComparingTo("50.00");

        TransactionResponse tx = result.transaction();
        assertThat(tx.type()).isEqualTo(TransactionType.TRANSFER);
        assertThat(tx.status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(tx.sourceAccountId()).isEqualTo(source.id());
        assertThat(tx.targetAccountId()).isEqualTo(target.id());
        assertThat(tx.sourceBalanceAfter()).isEqualByComparingTo("70.00");
        assertThat(tx.targetBalanceAfter()).isEqualByComparingTo("50.00");
        assertThat(countTransactions("type = 'TRANSFER' AND source_account_id = ?", source.id())).isEqualTo(1);
    }

    @Test
    void transfer_withInsufficientBalance_isRejected_recordedAsFailed_andChangesNothing() {
        AccountResponse source = accountWithBalance("10.00");
        AccountResponse target = accountWithBalance("20.00");

        assertThatThrownBy(() -> transfer(source.id(), target.id(), "30.00"))
                .isInstanceOf(InsufficientBalanceException.class);

        assertThat(balanceOf(source.id())).isEqualByComparingTo("10.00");
        assertThat(balanceOf(target.id())).isEqualByComparingTo("20.00");
        assertThat(failedOf(source.id())).singleElement().satisfies(failed -> {
            assertThat(failed.type()).isEqualTo(TransactionType.TRANSFER);
            assertThat(failed.sourceAccountId()).isEqualTo(source.id());
            assertThat(failed.targetAccountId()).isEqualTo(target.id());
            assertThat(failed.failureCode()).isEqualTo("INSUFFICIENT_BALANCE");
        });
        // the failed attempt is visible to the target account too
        assertThat(failedOf(target.id())).hasSize(1);
    }

    @Test
    void transfer_toInactiveAccount_isRejected_andSourceIsNotDebited() {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse target = accountWithBalance("0");
        accountService.updateStatus(target.id(), AccountStatus.INACTIVE);

        assertThatThrownBy(() -> transfer(source.id(), target.id(), "30.00"))
                .isInstanceOf(AccountInactiveException.class);

        assertThat(balanceOf(source.id())).isEqualByComparingTo("100.00");
        assertThat(balanceOf(target.id())).isEqualByComparingTo("0.00");
        assertThat(failedOf(source.id())).singleElement()
                .satisfies(failed -> assertThat(failed.failureCode()).isEqualTo("ACCOUNT_INACTIVE"));
    }

    @Test
    void transfer_fromInactiveAccount_isRejected() {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse target = accountWithBalance("0");
        accountService.updateStatus(source.id(), AccountStatus.INACTIVE);

        assertThatThrownBy(() -> transfer(source.id(), target.id(), "30.00"))
                .isInstanceOf(AccountInactiveException.class);

        assertThat(balanceOf(source.id())).isEqualByComparingTo("100.00");
    }

    @Test
    void transfer_toTheSameAccount_isRejectedAndNothingIsStored() {
        AccountResponse account = accountWithBalance("100.00");
        int before = history(account.id()).size();

        assertThatThrownBy(() -> transfer(account.id(), account.id(), "10.00"))
                .isInstanceOf(SameAccountTransferException.class);

        assertThat(balanceOf(account.id())).isEqualByComparingTo("100.00");
        assertThat(history(account.id())).hasSize(before);
    }

    @Test
    void transfer_toUnknownAccount_isNotFound_andSourceIsUntouched() {
        AccountResponse source = accountWithBalance("100.00");

        assertThatThrownBy(() -> transfer(source.id(), -1L, "10.00")).isInstanceOf(ResourceNotFoundException.class);

        assertThat(balanceOf(source.id())).isEqualByComparingTo("100.00");
    }

    @Test
    void transfer_betweenTwoAccountsOfTheSameCustomer_works() {
        var customer = newCustomer();
        AccountResponse checking = accountWithBalance(customer.id(), "100.00");
        AccountResponse savings = accountWithBalance(customer.id(), "0");

        transfer(checking.id(), savings.id(), "40.00");

        assertThat(balanceOf(checking.id())).isEqualByComparingTo("60.00");
        assertThat(balanceOf(savings.id())).isEqualByComparingTo("40.00");
    }

    @Test
    void totalMoneyIsConservedByTransfers() {
        AccountResponse a = accountWithBalance("100.00");
        AccountResponse b = accountWithBalance("50.00");

        transfer(a.id(), b.id(), "33.33");
        transfer(b.id(), a.id(), "10.01");
        transfer(a.id(), b.id(), "0.01");

        assertThat(balanceOf(a.id()).add(balanceOf(b.id()))).isEqualByComparingTo("150.00");
    }

    // ------------------------------------------------------------------ reversal

    @Test
    void reversingATransfer_restoresBothBalances_andKeepsTheOriginalRecord() {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse target = accountWithBalance("20.00");
        TransactionResponse original = transfer(source.id(), target.id(), "30.00").transaction();

        TransactionResult reversal = transactionService.reverse(original.id(), null, null);

        assertThat(balanceOf(source.id())).isEqualByComparingTo("100.00");
        assertThat(balanceOf(target.id())).isEqualByComparingTo("20.00");
        assertThat(reversal.transaction().type()).isEqualTo(TransactionType.REVERSAL);
        assertThat(reversal.transaction().status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(reversal.transaction().reversalOfId()).isEqualTo(original.id());
        assertThat(reversal.transaction().sourceAccountId()).isEqualTo(target.id());
        assertThat(reversal.transaction().targetAccountId()).isEqualTo(source.id());
        // the original entry is still there, unchanged
        TransactionResponse stillThere = queryService.getById(original.id());
        assertThat(stillThere.status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(stillThere.amount()).isEqualByComparingTo("30.00");
    }

    @Test
    void reversingADepositAndAWithdrawal_worksInBothDirections() {
        AccountResponse account = accountWithBalance("0");
        TransactionResponse dep = deposit(account.id(), "100.00");
        TransactionResponse wd = withdraw(account.id(), "40.00");

        transactionService.reverse(wd.id(), null, null);
        assertThat(balanceOf(account.id())).isEqualByComparingTo("100.00");

        transactionService.reverse(dep.id(), null, null);
        assertThat(balanceOf(account.id())).isEqualByComparingTo("0.00");
    }

    @Test
    void aTransactionCanOnlyBeReversedOnce() {
        AccountResponse account = accountWithBalance("100.00");
        TransactionResponse wd = withdraw(account.id(), "40.00");
        transactionService.reverse(wd.id(), null, null);

        assertThatThrownBy(() -> transactionService.reverse(wd.id(), null, null))
                .isInstanceOf(TransactionNotReversibleException.class);

        assertThat(balanceOf(account.id())).isEqualByComparingTo("100.00");
    }

    @Test
    void aReversalCannotBeReversed() {
        AccountResponse account = accountWithBalance("100.00");
        TransactionResponse wd = withdraw(account.id(), "40.00");
        TransactionResponse reversal = transactionService.reverse(wd.id(), null, null).transaction();

        assertThatThrownBy(() -> transactionService.reverse(reversal.id(), null, null))
                .isInstanceOf(TransactionNotReversibleException.class);
    }

    @Test
    void aFailedTransactionCannotBeReversed() {
        AccountResponse account = accountWithBalance("10.00");
        assertThatThrownBy(() -> withdraw(account.id(), "50.00")).isInstanceOf(InsufficientBalanceException.class);
        TransactionResponse failed = failedOf(account.id()).get(0);

        assertThatThrownBy(() -> transactionService.reverse(failed.id(), null, null))
                .isInstanceOf(TransactionNotReversibleException.class);
    }

    @Test
    void reversingAnUnknownTransaction_isNotFound() {
        assertThatThrownBy(() -> transactionService.reverse(-1L, null, null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aReversalThatCannotBeFunded_failsRecordedAndCanBeRetriedLater() {
        AccountResponse account = accountWithBalance("0");
        TransactionResponse dep = deposit(account.id(), "100.00");
        withdraw(account.id(), "80.00");   // the deposited money is mostly gone

        assertThatThrownBy(() -> transactionService.reverse(dep.id(), null, null))
                .isInstanceOf(InsufficientBalanceException.class);
        assertThat(balanceOf(account.id())).isEqualByComparingTo("20.00");
        assertThat(failedOf(account.id())).singleElement().satisfies(failed -> {
            assertThat(failed.type()).isEqualTo(TransactionType.REVERSAL);
            assertThat(failed.reversalOfId()).isEqualTo(dep.id());
        });

        // once the money is back, the very same reversal succeeds (a FAILED attempt does not block it)
        deposit(account.id(), "100.00");
        TransactionResult retry = transactionService.reverse(dep.id(), null, null);

        assertThat(retry.transaction().status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(balanceOf(account.id())).isEqualByComparingTo("20.00");
    }

    // ------------------------------------------------------------------ ledger protection

    @Test
    void financialRecords_cannotBeDeletedOrModified() {
        AccountResponse account = accountWithBalance("0");
        Long id = deposit(account.id(), "10.00").id();

        assertThatThrownBy(() -> jdbc.update("DELETE FROM transactions WHERE id = ?", id))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("cannot be deleted");
        assertThatThrownBy(() -> jdbc.update("UPDATE transactions SET amount = 1 WHERE id = ?", id))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("is final");

        assertThat(queryService.getById(id).amount()).isEqualByComparingTo("10.00");
    }

    @Test
    void database_rejectsANegativeBalance_evenWhenTheApplicationIsBypassed() {
        AccountResponse account = accountWithBalance("10.00");

        assertThatThrownBy(() -> jdbc.update("UPDATE accounts SET balance = -1 WHERE id = ?", account.id()))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ck_accounts_balance_non_negative");
    }
}
