package com.fintransfer.exception;

import java.math.BigDecimal;

public class InsufficientBalanceException extends BusinessException {

    public InsufficientBalanceException(Long accountId, BigDecimal balance, BigDecimal requested) {
        super(ErrorCode.INSUFFICIENT_BALANCE,
                "Insufficient balance on account " + accountId + ": available " + balance + ", requested " + requested);
    }

    @Override
    public boolean isRecordable() {
        return true;
    }
}
