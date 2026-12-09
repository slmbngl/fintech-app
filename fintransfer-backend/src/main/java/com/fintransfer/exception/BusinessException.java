package com.fintransfer.exception;

/** Base class of all expected, domain level failures. Mapped to an HTTP status through {@link ErrorCode}. */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;

    public BusinessException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }

    /**
     * Whether the rejected financial operation must be stored as a FAILED transaction record.
     * Only rejections of an operation on existing accounts are recorded (e.g. insufficient balance);
     * malformed or unresolvable requests are not.
     */
    public boolean isRecordable() {
        return false;
    }
}
