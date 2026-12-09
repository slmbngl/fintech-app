package com.fintransfer.mapper;

import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.entity.Account;
import com.fintransfer.entity.FinancialTransaction;

import org.springframework.stereotype.Component;

@Component
public class TransactionMapper {

    public TransactionResponse toResponse(FinancialTransaction tx) {
        return new TransactionResponse(
                tx.getId(),
                tx.getReference(),
                tx.getType(),
                tx.getStatus(),
                tx.getAmount(),
                accountId(tx.getSourceAccount()),
                accountId(tx.getTargetAccount()),
                tx.getSourceBalanceAfter(),
                tx.getTargetBalanceAfter(),
                tx.getReversalOf() == null ? null : tx.getReversalOf().getId(),
                tx.getIdempotencyKey(),
                tx.getDescription(),
                tx.getFailureCode(),
                tx.getFailureReason(),
                tx.getCreatedAt(),
                tx.getCompletedAt());
    }

    private static Long accountId(Account account) {
        return account == null ? null : account.getId();
    }
}
