package com.fintransfer.exception;

public class ResourceNotFoundException extends BusinessException {

    private ResourceNotFoundException(ErrorCode code, String message) {
        super(code, message);
    }

    public static ResourceNotFoundException customer(Long id) {
        return new ResourceNotFoundException(ErrorCode.CUSTOMER_NOT_FOUND, "Customer not found: " + id);
    }

    public static ResourceNotFoundException account(Long id) {
        return new ResourceNotFoundException(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found: " + id);
    }

    public static ResourceNotFoundException accountByNumber(String accountNumber) {
        return new ResourceNotFoundException(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found: " + accountNumber);
    }

    public static ResourceNotFoundException transaction(Long id) {
        return new ResourceNotFoundException(ErrorCode.TRANSACTION_NOT_FOUND, "Transaction not found: " + id);
    }

    public static ResourceNotFoundException transactionByReference(String reference) {
        return new ResourceNotFoundException(ErrorCode.TRANSACTION_NOT_FOUND,
                "Transaction not found for reference: " + reference);
    }
}
