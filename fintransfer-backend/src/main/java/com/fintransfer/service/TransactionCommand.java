package com.fintransfer.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.fintransfer.enums.TransactionType;
import com.fintransfer.exception.InvalidAmountException;
import com.fintransfer.exception.SameAccountTransferException;

/**
 * Internal, normalized description of one money movement. Deposit, withdrawal, transfer and reversal are all
 * the same operation: take {@code amount} from the source account (if any) and give it to the target account
 * (if any). A null source means the money comes from outside the system, a null target that it leaves it.
 */
public record TransactionCommand(
        TransactionType type,
        Long sourceAccountId,
        Long targetAccountId,
        BigDecimal amount,
        String idempotencyKey,
        Long reversalOfId,
        String description) {

    /** Largest value that fits NUMERIC(19,2). */
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999999999999.99");

    public static TransactionCommand deposit(Long accountId, BigDecimal amount, String idempotencyKey,
                                             String description) {
        return new TransactionCommand(TransactionType.DEPOSIT, null, accountId, amount, idempotencyKey, null,
                description);
    }

    public static TransactionCommand withdrawal(Long accountId, BigDecimal amount, String idempotencyKey,
                                                String description) {
        return new TransactionCommand(TransactionType.WITHDRAWAL, accountId, null, amount, idempotencyKey, null,
                description);
    }

    public static TransactionCommand transfer(Long sourceAccountId, Long targetAccountId, BigDecimal amount,
                                              String idempotencyKey, String description) {
        return new TransactionCommand(TransactionType.TRANSFER, sourceAccountId, targetAccountId, amount,
                idempotencyKey, null, description);
    }

    /**
     * Checks the rules that do not need the database and returns a copy whose amount has scale 2.
     * Rejections here are never stored as FAILED transactions.
     */
    public TransactionCommand validated() {
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidAmountException("Amount must be greater than zero");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new InvalidAmountException("Amount can have at most 2 decimal places");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidAmountException("Amount exceeds the maximum supported value");
        }
        if (sourceAccountId != null && sourceAccountId.equals(targetAccountId)) {
            throw new SameAccountTransferException();
        }
        return new TransactionCommand(type, sourceAccountId, targetAccountId,
                amount.setScale(2, RoundingMode.UNNECESSARY), idempotencyKey, reversalOfId, description);
    }
}
