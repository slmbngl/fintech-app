package com.fintransfer.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import com.fintransfer.entity.Account;
import com.fintransfer.entity.FinancialTransaction;
import com.fintransfer.enums.AccountStatus;
import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.enums.TransactionType;
import com.fintransfer.exception.AccountInactiveException;
import com.fintransfer.exception.IdempotencyConflictException;
import com.fintransfer.exception.InsufficientBalanceException;
import com.fintransfer.exception.ResourceNotFoundException;
import com.fintransfer.exception.TransactionNotReversibleException;
import com.fintransfer.mapper.TransactionMapper;
import com.fintransfer.repository.AccountRepository;
import com.fintransfer.repository.FinancialTransactionRepository;
import com.fintransfer.service.TransactionCommand;
import com.fintransfer.service.TransactionExecutor;
import com.fintransfer.service.TransactionResult;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TransactionExecutorTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private FinancialTransactionRepository transactionRepository;

    private TransactionExecutor executor;

    @BeforeEach
    void setUp() {
        executor = new TransactionExecutor(accountRepository, transactionRepository, new TransactionMapper(),
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(transactionRepository.saveAndFlush(any(FinancialTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void lockable(Account... accounts) {
        for (Account account : accounts) {
            when(accountRepository.findByIdForUpdate(account.getId())).thenReturn(Optional.of(account));
        }
    }

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }

    // ---------------------------------------------------------------- deposit / withdraw

    @Test
    void deposit_increasesBalance_andReturnsSuccessfulTransaction() {
        Account account = Fixtures.activeAccount(1, "100.00");
        lockable(account);

        TransactionResult result = executor.execute(
                TransactionCommand.deposit(1L, money("50.00"), null, "salary").validated());

        assertThat(account.getBalance()).isEqualByComparingTo("150.00");
        assertThat(result.replayed()).isFalse();
        assertThat(result.transaction().type()).isEqualTo(TransactionType.DEPOSIT);
        assertThat(result.transaction().status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(result.transaction().targetAccountId()).isEqualTo(1L);
        assertThat(result.transaction().sourceAccountId()).isNull();
        assertThat(result.transaction().targetBalanceAfter()).isEqualByComparingTo("150.00");
        assertThat(result.transaction().reference()).startsWith("TXN-20260115-");
    }

    @Test
    void withdraw_withSufficientBalance_decreasesBalance() {
        Account account = Fixtures.activeAccount(1, "100.00");
        lockable(account);

        TransactionResult result = executor.execute(
                TransactionCommand.withdrawal(1L, money("100.00"), null, null).validated());

        assertThat(account.getBalance()).isEqualByComparingTo("0.00");
        assertThat(result.transaction().status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(result.transaction().sourceBalanceAfter()).isEqualByComparingTo("0.00");
    }

    @Test
    void withdraw_withInsufficientBalance_throwsAndChangesNothing() {
        Account account = Fixtures.activeAccount(1, "100.00");
        lockable(account);

        assertThatThrownBy(() -> executor.execute(
                TransactionCommand.withdrawal(1L, money("100.01"), null, null).validated()))
                .isInstanceOf(InsufficientBalanceException.class);

        assertThat(account.getBalance()).isEqualByComparingTo("100.00");
        verify(transactionRepository, never()).saveAndFlush(any());
    }

    @Test
    void deposit_toInactiveAccount_isRejected() {
        Account account = Fixtures.account(1, "10.00", AccountStatus.INACTIVE);
        lockable(account);

        assertThatThrownBy(() -> executor.execute(
                TransactionCommand.deposit(1L, money("5.00"), null, null).validated()))
                .isInstanceOf(AccountInactiveException.class);

        assertThat(account.getBalance()).isEqualByComparingTo("10.00");
    }

    @Test
    void unknownAccount_isReportedAsNotFound() {
        assertThatThrownBy(() -> executor.execute(
                TransactionCommand.deposit(99L, money("5.00"), null, null).validated()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------------------------------------------------------------- transfer

    @Test
    void transfer_movesMoneyFromSourceToTarget() {
        Account source = Fixtures.activeAccount(1, "100.00");
        Account target = Fixtures.activeAccount(2, "20.00");
        lockable(source, target);

        TransactionResult result = executor.execute(
                TransactionCommand.transfer(1L, 2L, money("30.00"), "key-1", null).validated());

        assertThat(source.getBalance()).isEqualByComparingTo("70.00");
        assertThat(target.getBalance()).isEqualByComparingTo("50.00");
        assertThat(result.transaction().type()).isEqualTo(TransactionType.TRANSFER);
        assertThat(result.transaction().sourceBalanceAfter()).isEqualByComparingTo("70.00");
        assertThat(result.transaction().targetBalanceAfter()).isEqualByComparingTo("50.00");
    }

    @Test
    void transfer_withInsufficientBalance_changesNeitherAccount() {
        Account source = Fixtures.activeAccount(1, "10.00");
        Account target = Fixtures.activeAccount(2, "20.00");
        lockable(source, target);

        assertThatThrownBy(() -> executor.execute(
                TransactionCommand.transfer(1L, 2L, money("30.00"), "key-1", null).validated()))
                .isInstanceOf(InsufficientBalanceException.class);

        assertThat(source.getBalance()).isEqualByComparingTo("10.00");
        assertThat(target.getBalance()).isEqualByComparingTo("20.00");
    }

    @Test
    void transfer_toInactiveTarget_isRejectedAndSourceIsNotDebited() {
        Account source = Fixtures.activeAccount(1, "100.00");
        Account target = Fixtures.account(2, "0.00", AccountStatus.INACTIVE);
        lockable(source, target);

        assertThatThrownBy(() -> executor.execute(
                TransactionCommand.transfer(1L, 2L, money("30.00"), "key-1", null).validated()))
                .isInstanceOf(AccountInactiveException.class);

        assertThat(source.getBalance()).isEqualByComparingTo("100.00");
        assertThat(target.getBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void transfer_fromInactiveSource_isRejected() {
        Account source = Fixtures.account(1, "100.00", AccountStatus.INACTIVE);
        Account target = Fixtures.activeAccount(2, "0.00");
        lockable(source, target);

        assertThatThrownBy(() -> executor.execute(
                TransactionCommand.transfer(1L, 2L, money("30.00"), "key-1", null).validated()))
                .isInstanceOf(AccountInactiveException.class);
    }

    @Test
    void transfer_locksAccountsInAscendingIdOrder_whateverTheDirection() {
        Account high = Fixtures.activeAccount(9, "100.00");
        Account low = Fixtures.activeAccount(2, "0.00");
        lockable(high, low);

        // source id (9) is larger than target id (2): the lower id must still be locked first
        executor.execute(TransactionCommand.transfer(9L, 2L, money("10.00"), "key-1", null).validated());

        InOrder order = inOrder(accountRepository);
        order.verify(accountRepository).findByIdForUpdate(2L);
        order.verify(accountRepository).findByIdForUpdate(9L);
    }

    // ---------------------------------------------------------------- idempotency

    private FinancialTransaction existingTransfer(Account source, Account target, String amount, String key) {
        FinancialTransaction existing = FinancialTransaction.pending("TXN-OLD", TransactionType.TRANSFER,
                money(amount), source, target, key, null, null, NOW);
        existing.markSuccess(source.getBalance(), target.getBalance(), NOW);
        return existing;
    }

    @Test
    void execute_withAlreadyUsedKey_replaysStoredResultWithoutMovingMoney() {
        Account source = Fixtures.activeAccount(1, "70.00");
        Account target = Fixtures.activeAccount(2, "50.00");
        lockable(source, target);
        when(transactionRepository.findByIdempotencyKey("key-1"))
                .thenReturn(Optional.of(existingTransfer(source, target, "30.00", "key-1")));

        TransactionResult result = executor.execute(
                TransactionCommand.transfer(1L, 2L, money("30.00"), "key-1", null).validated());

        assertThat(result.replayed()).isTrue();
        assertThat(result.transaction().reference()).isEqualTo("TXN-OLD");
        assertThat(source.getBalance()).isEqualByComparingTo("70.00");
        assertThat(target.getBalance()).isEqualByComparingTo("50.00");
        verify(transactionRepository, never()).saveAndFlush(any());
    }

    @Test
    void execute_withUsedKeyButDifferentAmount_isAConflict() {
        Account source = Fixtures.activeAccount(1, "70.00");
        Account target = Fixtures.activeAccount(2, "50.00");
        lockable(source, target);
        when(transactionRepository.findByIdempotencyKey("key-1"))
                .thenReturn(Optional.of(existingTransfer(source, target, "30.00", "key-1")));

        assertThatThrownBy(() -> executor.execute(
                TransactionCommand.transfer(1L, 2L, money("31.00"), "key-1", null).validated()))
                .isInstanceOf(IdempotencyConflictException.class);
    }

    @Test
    void findReplay_withoutKey_returnsEmpty() {
        assertThat(executor.findReplay(TransactionCommand.deposit(1L, money("1.00"), null, null))).isEmpty();
    }

    // ---------------------------------------------------------------- reversal

    private FinancialTransaction storedTransaction(long id, TransactionType type, TransactionStatus status,
                                                   Account source, Account target) {
        FinancialTransaction tx = FinancialTransaction.pending("TXN-" + id, type, money("30.00"), source, target,
                null, null, null, NOW);
        ReflectionTestUtils.setField(tx, "id", id);
        ReflectionTestUtils.setField(tx, "status", status);
        when(transactionRepository.findById(id)).thenReturn(Optional.of(tx));
        return tx;
    }

    @Test
    void planReversal_ofTransfer_swapsSourceAndTarget() {
        Account a = Fixtures.activeAccount(1, "70.00");
        Account b = Fixtures.activeAccount(2, "50.00");
        storedTransaction(5, TransactionType.TRANSFER, TransactionStatus.SUCCESS, a, b);

        TransactionCommand plan = executor.planReversal(5L, null, null);

        assertThat(plan.type()).isEqualTo(TransactionType.REVERSAL);
        assertThat(plan.sourceAccountId()).isEqualTo(2L);
        assertThat(plan.targetAccountId()).isEqualTo(1L);
        assertThat(plan.amount()).isEqualByComparingTo("30.00");
        assertThat(plan.reversalOfId()).isEqualTo(5L);
        assertThat(plan.description()).isEqualTo("Reversal of TXN-5");
    }

    @Test
    void planReversal_ofDeposit_takesMoneyOutOfTheAccount() {
        Account a = Fixtures.activeAccount(1, "100.00");
        storedTransaction(6, TransactionType.DEPOSIT, TransactionStatus.SUCCESS, null, a);

        TransactionCommand plan = executor.planReversal(6L, null, "oops");

        assertThat(plan.sourceAccountId()).isEqualTo(1L);
        assertThat(plan.targetAccountId()).isNull();
        assertThat(plan.description()).isEqualTo("oops");
    }

    @Test
    void executingAReversal_restoresBothBalances() {
        Account a = Fixtures.activeAccount(1, "70.00");
        Account b = Fixtures.activeAccount(2, "50.00");
        lockable(a, b);
        storedTransaction(5, TransactionType.TRANSFER, TransactionStatus.SUCCESS, a, b);

        TransactionResult result = executor.execute(executor.planReversal(5L, null, null).validated());

        assertThat(a.getBalance()).isEqualByComparingTo("100.00");
        assertThat(b.getBalance()).isEqualByComparingTo("20.00");
        assertThat(result.transaction().type()).isEqualTo(TransactionType.REVERSAL);
        assertThat(result.transaction().status()).isEqualTo(TransactionStatus.SUCCESS);
    }

    @Test
    void planReversal_ofUnknownTransaction_isNotFound() {
        assertThatThrownBy(() -> executor.planReversal(404L, null, null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void planReversal_ofFailedTransaction_isRejected() {
        Account a = Fixtures.activeAccount(1, "70.00");
        storedTransaction(7, TransactionType.WITHDRAWAL, TransactionStatus.FAILED, a, null);

        assertThatThrownBy(() -> executor.planReversal(7L, null, null))
                .isInstanceOf(TransactionNotReversibleException.class);
    }

    @Test
    void planReversal_ofAReversal_isRejected() {
        Account a = Fixtures.activeAccount(1, "70.00");
        storedTransaction(8, TransactionType.REVERSAL, TransactionStatus.SUCCESS, a, null);

        assertThatThrownBy(() -> executor.planReversal(8L, null, null))
                .isInstanceOf(TransactionNotReversibleException.class);
    }

    @Test
    void planReversal_ofAlreadyReversedTransaction_isRejected() {
        Account a = Fixtures.activeAccount(1, "70.00");
        storedTransaction(9, TransactionType.WITHDRAWAL, TransactionStatus.SUCCESS, a, null);
        when(transactionRepository.existsReversalOf(9L, TransactionStatus.FAILED)).thenReturn(true);

        assertThatThrownBy(() -> executor.planReversal(9L, null, null))
                .isInstanceOf(TransactionNotReversibleException.class)
                .hasMessageContaining("already reversed");
    }
}
