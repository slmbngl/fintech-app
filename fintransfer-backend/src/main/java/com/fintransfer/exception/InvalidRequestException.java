package com.fintransfer.exception;

/** Request-level validation failure that Bean Validation cannot express (cross-field rules, header rules...). */
public class InvalidRequestException extends BusinessException {

    public InvalidRequestException(String message) {
        super(ErrorCode.VALIDATION_ERROR, message);
    }
}
