package com.fintransfer.exception;

public class AccountInactiveException extends BusinessException {

    public AccountInactiveException(Long accountId) {
        super(ErrorCode.ACCOUNT_INACTIVE, "Account " + accountId + " is inactive; financial operations are not allowed");
    }

    @Override
    public boolean isRecordable() {
        return true;
    }
}
