package com.fintransfer.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import com.fintransfer.dto.request.DepositRequest;
import com.fintransfer.dto.request.TransferRequest;
import com.fintransfer.dto.request.WithdrawRequest;
import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.enums.TransactionType;
import com.fintransfer.exception.ErrorCode;
import com.fintransfer.exception.InsufficientBalanceException;
import com.fintransfer.exception.InvalidAmountException;
import com.fintransfer.exception.InvalidRequestException;
import com.fintransfer.exception.ResourceNotFoundException;
import com.fintransfer.exception.SameAccountTransferException;
import com.fintransfer.service.FailedTransactionRecorder;
import com.fintransfer.service.TransactionCommand;
import com.fintransfer.service.TransactionExecutor;
import com.fintransfer.service.TransactionResult;
import com.fintransfer.service.TransactionService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private TransactionExecutor executor;
    @Mock
    private FailedTransactionRecorder recorder;

    private TransactionService service;

    @BeforeEach
    void setUp() {
        service = new TransactionService(executor, recorder);
    }

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }

    private static TransactionResponse response(TransactionType type) {
        return new TransactionResponse(1L, "TXN-1", type, TransactionStatus.SUCCESS, money("10.00"), null, 1L,
                null, money("10.00"), null, null, null, null, null, null, null);
    }

    @Test
    void transfer_withoutIdempotencyKey_isRejected() {
        TransferRequest request = new TransferRequest(1L, 2L, money("10.00"), null);

        assertThatThrownBy(() -> service.transfer(request, null)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> service.transfer(request, "  ")).isInstanceOf(InvalidRequestException.class);
        verifyNoInteractions(executor);
    }

    @Test
    void transfer_withTooLongKey_isRejected() {
        TransferRequest request = new TransferRequest(1L, 2L, money("10.00"), null);

        assertThatThrownBy(() -> service.transfer(request, "k".repeat(101)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void transfer_toTheSameAccount_isRejectedBeforeAnythingIsExecutedOrRecorded() {
        TransferRequest request = new TransferRequest(5L, 5L, money("10.00"), null);

        assertThatThrownBy(() -> service.transfer(request, "key-1"))
                .isInstanceOf(SameAccountTransferException.class);

        verifyNoInteractions(executor, recorder);
    }

    @Test
    void nonPositiveOrOverPreciseAmounts_areRejected() {
        assertThatThrownBy(() -> service.deposit(new DepositRequest(1L, money("0"), null), null))
                .isInstanceOf(InvalidAmountException.class);
        assertThatThrownBy(() -> service.deposit(new DepositRequest(1L, money("-5.00"), null), null))
                .isInstanceOf(InvalidAmountException.class);
        assertThatThrownBy(() -> service.withdraw(new WithdrawRequest(1L, money("1.005"), null), null))
                .isInstanceOf(InvalidAmountException.class);
        assertThatThrownBy(() -> service.deposit(new DepositRequest(1L, null, null), null))
                .isInstanceOf(InvalidAmountException.class);

        verifyNoInteractions(executor, recorder);
    }

    @Test
    void deposit_delegatesToExecutorWithNormalizedCommand() {
        when(executor.findReplay(any())).thenReturn(Optional.empty());
        when(executor.execute(any())).thenReturn(new TransactionResult(response(TransactionType.DEPOSIT), false));

        TransactionResult result = service.deposit(new DepositRequest(1L, money("10"), "salary"), " key-1 ");

        assertThat(result.replayed()).isFalse();
        org.mockito.ArgumentCaptor<TransactionCommand> captor =
                org.mockito.ArgumentCaptor.forClass(TransactionCommand.class);
        verify(executor).execute(captor.capture());
        assertThat(captor.getValue().type()).isEqualTo(TransactionType.DEPOSIT);
        assertThat(captor.getValue().idempotencyKey()).isEqualTo("key-1");
        assertThat(captor.getValue().amount().scale()).isEqualTo(2);
        assertThat(captor.getValue().targetAccountId()).isEqualTo(1L);
    }

    @Test
    void repeatedRequest_isReplayedWithoutExecuting() {
        when(executor.findReplay(any())).thenReturn(Optional.of(response(TransactionType.TRANSFER)));

        TransactionResult result = service.transfer(new TransferRequest(1L, 2L, money("10.00"), null), "key-1");

        assertThat(result.replayed()).isTrue();
        verify(executor, never()).execute(any());
    }

    @Test
    void insufficientBalance_isRecordedAsFailedAndRethrown() {
        when(executor.findReplay(any())).thenReturn(Optional.empty());
        InsufficientBalanceException rejection = new InsufficientBalanceException(1L, money("5.00"), money("10.00"));
        when(executor.execute(any())).thenThrow(rejection);

        assertThatThrownBy(() -> service.withdraw(new WithdrawRequest(1L, money("10.00"), null), null))
                .isSameAs(rejection);

        verify(recorder).recordFailure(any(TransactionCommand.class), any(InsufficientBalanceException.class));
    }

    @Test
    void unknownAccount_isNotRecordedAsFailedTransaction() {
        when(executor.findReplay(any())).thenReturn(Optional.empty());
        when(executor.execute(any())).thenThrow(ResourceNotFoundException.account(99L));

        assertThatThrownBy(() -> service.deposit(new DepositRequest(99L, money("10.00"), null), null))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting(ex -> ((ResourceNotFoundException) ex).getCode())
                .isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND);

        verifyNoInteractions(recorder);
    }

    @Test
    void problemWhileRecordingFailure_doesNotHideTheOriginalError() {
        when(executor.findReplay(any())).thenReturn(Optional.empty());
        InsufficientBalanceException rejection = new InsufficientBalanceException(1L, money("5.00"), money("10.00"));
        when(executor.execute(any())).thenThrow(rejection);
        doThrow(new IllegalStateException("db down")).when(recorder).recordFailure(any(), any());

        assertThatThrownBy(() -> service.withdraw(new WithdrawRequest(1L, money("10.00"), null), null))
                .isSameAs(rejection);
    }

    @Test
    void reverse_buildsPlanFromExecutorAndExecutesIt() {
        TransactionCommand plan = new TransactionCommand(TransactionType.REVERSAL, 2L, 1L, money("30.00"), null,
                5L, "Reversal of TXN-5");
        when(executor.planReversal(5L, null, null)).thenReturn(plan);
        when(executor.findReplay(any())).thenReturn(Optional.empty());
        when(executor.execute(any())).thenReturn(new TransactionResult(response(TransactionType.REVERSAL), false));

        TransactionResult result = service.reverse(5L, null, null);

        assertThat(result.transaction().type()).isEqualTo(TransactionType.REVERSAL);
        verify(executor).execute(any());
    }
}
