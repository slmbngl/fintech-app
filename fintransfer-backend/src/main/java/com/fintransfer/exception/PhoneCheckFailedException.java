package com.fintransfer.exception;

/** The last digits of the phone number did not match. Says nothing about what the right answer looks like. */
public class PhoneCheckFailedException extends BusinessException {

    public PhoneCheckFailedException() {
        super(ErrorCode.PHONE_CHECK_FAILED, "The phone number digits do not match");
    }
}