package com.fintransfer.exception;

/** Deliberately vague: never reveals whether the email or the password was wrong. */
public class InvalidCredentialsException extends BusinessException {

    public InvalidCredentialsException() {
        super(ErrorCode.INVALID_CREDENTIALS, "Invalid email or password");
    }
}
