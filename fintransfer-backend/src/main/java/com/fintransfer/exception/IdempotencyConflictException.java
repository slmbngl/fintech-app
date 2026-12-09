package com.fintransfer.exception;

public class IdempotencyConflictException extends BusinessException {

    public IdempotencyConflictException(String idempotencyKey) {
        super(ErrorCode.IDEMPOTENCY_KEY_CONFLICT,
                "Idempotency-Key '" + idempotencyKey + "' was already used with a different request");
    }
}
