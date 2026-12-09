package com.fintransfer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;

import com.fintransfer.dto.request.DepositRequest;
import com.fintransfer.dto.request.TransferRequest;
import com.fintransfer.dto.request.WithdrawRequest;
import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.exception.IdempotencyConflictException;
import com.fintransfer.exception.InsufficientBalanceException;
import com.fintransfer.exception.InvalidRequestException;
import com.fintransfer.service.TransactionResult;

import org.junit.jupiter.api.Test;

class IdempotencyIT extends AbstractIntegrationTest {

    private static String newKey() {
        return UUID.randomUUID().toString();
    }

    @Test
    void repeatedTransferWithTheSameKey_isReplayed_andMovesMoneyOnlyOnce() {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse target = accountWithBalance("0");
        String key = newKey();

        TransactionResult first = transfer(source.id(), target.id(), "30.00", key);
        TransactionResult second = transfer(source.id(), target.id(), "30.00", key);
        TransactionResult third = transfer(source.id(), target.id(), "30.00", key);

        assertThat(first.replayed()).isFalse();
        assertThat(second.replayed()).isTrue();
        assertThat(third.replayed()).isTrue();
        assertThat(second.transaction().reference()).isEqualTo(first.transaction().reference());
        assertThat(second.transaction().id()).isEqualTo(first.transaction().id());
        assertThat(balanceOf(source.id())).isEqualByComparingTo("70.00");
        assertThat(balanceOf(target.id())).isEqualByComparingTo("30.00");
        assertThat(countTransactions("idempotency_key = ?", key)).isEqualTo(1);
    }

    @Test
    void sameKeyWithDifferentAmount_isAConflict_andMovesNothing() {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse target = accountWithBalance("0");
        String key = newKey();
        transfer(source.id(), target.id(), "30.00", key);

        assertThatThrownBy(() -> transfer(source.id(), target.id(), "31.00", key))
                .isInstanceOf(IdempotencyConflictException.class);

        assertThat(balanceOf(source.id())).isEqualByComparingTo("70.00");
        assertThat(balanceOf(target.id())).isEqualByComparingTo("30.00");
    }

    @Test
    void sameKeyWithDifferentTarget_isAConflict() {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse target = accountWithBalance("0");
        AccountResponse other = accountWithBalance("0");
        String key = newKey();
        transfer(source.id(), target.id(), "30.00", key);

        assertThatThrownBy(() -> transfer(source.id(), other.id(), "30.00", key))
                .isInstanceOf(IdempotencyConflictException.class);

        assertThat(balanceOf(other.id())).isEqualByComparingTo("0.00");
    }

    @Test
    void transferWithoutKey_isRejected_andMovesNothing() {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse target = accountWithBalance("0");

        assertThatThrownBy(() -> transactionService.transfer(
                new TransferRequest(source.id(), target.id(), new BigDecimal("10.00"), null), null))
                .isInstanceOf(InvalidRequestException.class);

        assertThat(balanceOf(source.id())).isEqualByComparingTo("100.00");
    }

    @Test
    void differentKeys_areIndependentTransfers() {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse target = accountWithBalance("0");

        transfer(source.id(), target.id(), "10.00", newKey());
        transfer(source.id(), target.id(), "10.00", newKey());

        assertThat(balanceOf(source.id())).isEqualByComparingTo("80.00");
        assertThat(balanceOf(target.id())).isEqualByComparingTo("20.00");
    }

    @Test
    void depositWithAKey_isIdempotentToo() {
        AccountResponse account = accountWithBalance("0");
        String key = newKey();
        DepositRequest request = new DepositRequest(account.id(), new BigDecimal("25.00"), null);

        TransactionResult first = transactionService.deposit(request, key);
        TransactionResult second = transactionService.deposit(request, key);

        assertThat(second.replayed()).isTrue();
        assertThat(second.transaction().reference()).isEqualTo(first.transaction().reference());
        assertThat(balanceOf(account.id())).isEqualByComparingTo("25.00");
    }

    @Test
    void failedRequestRetriedWithTheSameKey_returnsTheStoredFailure_withoutANewRecord() {
        AccountResponse account = accountWithBalance("10.00");
        String key = newKey();
        WithdrawRequest request = new WithdrawRequest(account.id(), new BigDecimal("50.00"), null);

        assertThatThrownBy(() -> transactionService.withdraw(request, key))
                .isInstanceOf(InsufficientBalanceException.class);
        TransactionResult retry = transactionService.withdraw(request, key);

        assertThat(retry.replayed()).isTrue();
        assertThat(retry.transaction().status()).isEqualTo(TransactionStatus.FAILED);
        assertThat(retry.transaction().failureCode()).isEqualTo("INSUFFICIENT_BALANCE");
        assertThat(countTransactions("idempotency_key = ?", key)).isEqualTo(1);
        assertThat(balanceOf(account.id())).isEqualByComparingTo("10.00");
    }

    @Test
    void reversalWithAKey_isIdempotent() {
        AccountResponse account = accountWithBalance("100.00");
        TransactionResponse withdrawal = withdraw(account.id(), "40.00");
        String key = newKey();

        TransactionResult first = transactionService.reverse(withdrawal.id(), null, key);
        TransactionResult second = transactionService.reverse(withdrawal.id(), null, key);

        assertThat(first.replayed()).isFalse();
        assertThat(second.replayed()).isTrue();
        assertThat(second.transaction().reference()).isEqualTo(first.transaction().reference());
        assertThat(balanceOf(account.id())).isEqualByComparingTo("100.00");
    }
}
