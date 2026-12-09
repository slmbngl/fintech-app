package com.fintransfer.exception;

public class TransactionNotReversibleException extends BusinessException {

    public TransactionNotReversibleException(String message) {
        super(ErrorCode.TRANSACTION_NOT_REVERSIBLE, message);
    }
}
