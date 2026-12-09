package com.fintransfer.exception;

public class SameAccountTransferException extends BusinessException {

    public SameAccountTransferException() {
        super(ErrorCode.SAME_ACCOUNT_TRANSFER, "Source and target account must be different");
    }
}
