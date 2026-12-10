package com.fintransfer.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    CUSTOMER_NOT_FOUND(HttpStatus.NOT_FOUND),
    ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND),
    TRANSACTION_NOT_FOUND(HttpStatus.NOT_FOUND),
    DUPLICATE_EMAIL(HttpStatus.CONFLICT),
    INSUFFICIENT_BALANCE(HttpStatus.UNPROCESSABLE_ENTITY),
    ACCOUNT_INACTIVE(HttpStatus.UNPROCESSABLE_ENTITY),
    INVALID_AMOUNT(HttpStatus.BAD_REQUEST),
    SAME_ACCOUNT_TRANSFER(HttpStatus.BAD_REQUEST),
    IDEMPOTENCY_KEY_CONFLICT(HttpStatus.CONFLICT),
    TRANSACTION_NOT_REVERSIBLE(HttpStatus.CONFLICT),
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST),
    RESOURCE_BUSY(HttpStatus.SERVICE_UNAVAILABLE),
    DATA_CONFLICT(HttpStatus.CONFLICT),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    INVALID_RESET_TOKEN(HttpStatus.BAD_REQUEST),
    PHONE_CHECK_FAILED(HttpStatus.BAD_REQUEST),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus httpStatus;

    ErrorCode(HttpStatus httpStatus) {
        this.httpStatus = httpStatus;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }
}
