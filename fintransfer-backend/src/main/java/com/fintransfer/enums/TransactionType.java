package com.fintransfer.enums;

public enum TransactionType {
    DEPOSIT,
    WITHDRAWAL,
    TRANSFER,
    /** Compensating entry that undoes an earlier SUCCESS transaction. The original is never modified. */
    REVERSAL
}
