package com.fintransfer.exception;

/** Deliberately vague: unknown, already used and expired links all look the same from outside. */
public class InvalidResetTokenException extends BusinessException {

    public InvalidResetTokenException() {
        super(ErrorCode.INVALID_RESET_TOKEN, "The password reset link is invalid or has expired");
    }
}