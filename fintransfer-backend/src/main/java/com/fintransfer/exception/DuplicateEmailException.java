package com.fintransfer.exception;

public class DuplicateEmailException extends BusinessException {

    public DuplicateEmailException(String email) {
        super(ErrorCode.DUPLICATE_EMAIL, "A customer with this email already exists: " + email);
    }
}
