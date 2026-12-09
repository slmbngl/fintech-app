package com.fintransfer.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;

import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.entity.Account;
import com.fintransfer.entity.FinancialTransaction;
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

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only place where balances change. Each call to {@link #execute} is ONE database transaction, so a
 * money movement is atomic: either every balance change and the ledger entry are committed together, or
 * (on any exception) none of them are.
 *
 * <p>This is a separate bean from {@link TransactionService} on purpose: when a business rule rejects an
 * operation, the transaction here rolls back first, and only then does the caller store the FAILED record in
 * a fresh transaction. Doing both in one method would either lose the FAILED record with the rollback or
 * force the balance changes to be committed.
 */
@Component
public class TransactionExecutor {

    private final AccountRepository accountRepository;
    private final FinancialTransactionRepository transactionRepository;
    private final TransactionMapper transactionMapper;
    private final Clock clock;

    public TransactionExecutor(AccountRepository accountRepository,
                               FinancialTransactionRepository transactionRepository,
                               TransactionMapper transactionMapper,
                               Clock clock) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.transactionMapper = transactionMapper;
        this.clock = clock;
    }

    /** Returns the stored result when the command's Idempotency-Key was already used (cheap pre-check). */
    @Transactional(readOnly = true)
    public Optional<TransactionResponse> findReplay(TransactionCommand command) {
        if (command.idempotencyKey() == null) {
            return Optional.empty();
        }
        return transactionRepository.findByIdempotencyKey(command.idempotencyKey())
                .map(existing -> replayOf(existing, command));
    }

    /**
     * Builds the command that undoes {@code originalId}: the money flows in the opposite direction.
     * Rejections here are preconditions on the original and are not stored as FAILED records.
     */
    @Transactional(readOnly = true)
    public TransactionCommand planReversal(Long originalId, String idempotencyKey, String description) {
        if (idempotencyKey != null) {
            // A retried reversal request must replay, even though the original is "already reversed" by now.
            Optional<FinancialTransaction> previous = transactionRepository.findByIdempotencyKey(idempotencyKey);
            if (previous.isPresent() && Objects.equals(idOf(previous.get().getReversalOf()), originalId)) {
                return commandOf(previous.get());
            }
        }
        FinancialTransaction original = transactionRepository.findById(originalId)
                .orElseThrow(() -> ResourceNotFoundException.transaction(originalId));
        if (original.getType() == TransactionType.REVERSAL) {
            throw new TransactionNotReversibleException("A reversal cannot be reversed");
        }
        if (original.getStatus() != TransactionStatus.SUCCESS) {
            throw new TransactionNotReversibleException(
                    "Only SUCCESS transactions can be reversed; transaction " + originalId + " is "
                            + original.getStatus());
        }
        if (transactionRepository.existsReversalOf(originalId, TransactionStatus.FAILED)) {
            throw new TransactionNotReversibleException("Transaction " + originalId + " was already reversed");
        }
        return new TransactionCommand(
                TransactionType.REVERSAL,
                idOf(original.getTargetAccount()),   // money goes back from the old target ...
                idOf(original.getSourceAccount()),   // ... to the old source
                original.getAmount(),
                idempotencyKey,
                originalId,
                description != null ? description : "Reversal of " + original.getReference());
    }

    @Transactional
    public TransactionResult execute(TransactionCommand command) {
        // 1. Lock every involved account, always in ascending id order. Two concurrent transfers A->B and
        //    B->A therefore both lock the lower id first, so they queue up instead of deadlocking.
        Map<Long, Account> locked = lockAccountsInOrder(command);

        // 2. Idempotency re-check UNDER the lock: a concurrent request with the same key may have committed
        //    between the caller's pre-check and now.
        if (command.idempotencyKey() != null) {
            Optional<FinancialTransaction> existing =
                    transactionRepository.findByIdempotencyKey(command.idempotencyKey());
            if (existing.isPresent()) {
                return new TransactionResult(replayOf(existing.get(), command), true);
            }
        }

        Account source = command.sourceAccountId() == null ? null : locked.get(command.sourceAccountId());
        Account target = command.targetAccountId() == null ? null : locked.get(command.targetAccountId());

        // 3. Business rules, evaluated on the locked (therefore current) state.
        if (command.type() == TransactionType.REVERSAL
                && transactionRepository.existsReversalOf(command.reversalOfId(), TransactionStatus.FAILED)) {
            throw new TransactionNotReversibleException(
                    "Transaction " + command.reversalOfId() + " was already reversed");
        }
        requireActive(source);
        requireActive(target);
        if (source != null && !source.hasSufficientBalance(command.amount())) {
            throw new InsufficientBalanceException(source.getId(), source.getBalance(), command.amount());
        }

        // 4. Ledger entry starts as PENDING (flushed so it exists in the database), balances move,
        //    then the entry becomes SUCCESS. Everything commits together.
        Instant now = clock.instant();
        FinancialTransaction reversalOf = command.reversalOfId() == null
                ? null : transactionRepository.getReferenceById(command.reversalOfId());
        FinancialTransaction transaction = FinancialTransaction.pending(
                TransactionReferences.generate(now), command.type(), command.amount(), source, target,
                command.idempotencyKey(), reversalOf, command.description(), now);
        transactionRepository.saveAndFlush(transaction);

        if (source != null) {
            source.debit(command.amount());
        }
        if (target != null) {
            target.credit(command.amount());
        }
        transaction.markSuccess(
                source == null ? null : source.getBalance(),
                target == null ? null : target.getBalance(),
                clock.instant());

        return new TransactionResult(transactionMapper.toResponse(transaction), false);
    }

    private Map<Long, Account> lockAccountsInOrder(TransactionCommand command) {
        SortedSet<Long> ids = new TreeSet<>();
        if (command.sourceAccountId() != null) {
            ids.add(command.sourceAccountId());
        }
        if (command.targetAccountId() != null) {
            ids.add(command.targetAccountId());
        }
        Map<Long, Account> locked = new LinkedHashMap<>();
        for (Long id : ids) {
            Account account = accountRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> ResourceNotFoundException.account(id));
            locked.put(id, account);
        }
        return locked;
    }

    private static void requireActive(Account account) {
        if (account != null && !account.isActive()) {
            throw new AccountInactiveException(account.getId());
        }
    }

    private TransactionResponse replayOf(FinancialTransaction existing, TransactionCommand command) {
        if (!matches(existing, command)) {
            throw new IdempotencyConflictException(command.idempotencyKey());
        }
        return transactionMapper.toResponse(existing);
    }

    /** Same key must mean same request: type, amount, accounts and reversal target must be identical. */
    private static boolean matches(FinancialTransaction existing, TransactionCommand command) {
        return existing.getType() == command.type()
                && existing.getAmount().compareTo(command.amount()) == 0
                && Objects.equals(idOf(existing.getSourceAccount()), command.sourceAccountId())
                && Objects.equals(idOf(existing.getTargetAccount()), command.targetAccountId())
                && Objects.equals(idOf(existing.getReversalOf()), command.reversalOfId());
    }

    private static TransactionCommand commandOf(FinancialTransaction existing) {
        return new TransactionCommand(existing.getType(), idOf(existing.getSourceAccount()),
                idOf(existing.getTargetAccount()), existing.getAmount(), existing.getIdempotencyKey(),
                idOf(existing.getReversalOf()), existing.getDescription());
    }

    private static Long idOf(Account account) {
        return account == null ? null : account.getId();
    }

    private static Long idOf(FinancialTransaction transaction) {
        return transaction == null ? null : transaction.getId();
    }
}
