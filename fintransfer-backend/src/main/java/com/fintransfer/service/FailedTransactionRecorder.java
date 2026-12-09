package com.fintransfer.service;

import java.time.Clock;
import java.time.Instant;

import com.fintransfer.entity.Account;
import com.fintransfer.entity.FinancialTransaction;
import com.fintransfer.exception.BusinessException;
import com.fintransfer.repository.AccountRepository;
import com.fintransfer.repository.FinancialTransactionRepository;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores a rejected operation as a FAILED ledger entry. It runs in its own transaction, after the failed
 * business transaction has been rolled back, so a FAILED entry never carries a balance change.
 */
@Component
public class FailedTransactionRecorder {

    private final AccountRepository accountRepository;
    private final FinancialTransactionRepository transactionRepository;
    private final Clock clock;

    public FailedTransactionRecorder(AccountRepository accountRepository,
                                     FinancialTransactionRepository transactionRepository,
                                     Clock clock) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(TransactionCommand command, BusinessException cause) {
        Instant now = clock.instant();
        Account source = command.sourceAccountId() == null
                ? null : accountRepository.getReferenceById(command.sourceAccountId());
        Account target = command.targetAccountId() == null
                ? null : accountRepository.getReferenceById(command.targetAccountId());
        FinancialTransaction reversalOf = command.reversalOfId() == null
                ? null : transactionRepository.getReferenceById(command.reversalOfId());

        FinancialTransaction failed = FinancialTransaction.failed(
                TransactionReferences.generate(now), command.type(), command.amount(), source, target,
                command.idempotencyKey(), reversalOf, command.description(),
                cause.getCode().name(), cause.getMessage(), now);
        transactionRepository.saveAndFlush(failed);
    }
}
