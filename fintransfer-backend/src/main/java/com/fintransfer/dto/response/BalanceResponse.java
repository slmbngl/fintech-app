package com.fintransfer.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

import com.fintransfer.enums.AccountStatus;

public record BalanceResponse(
        Long accountId,
        String accountNumber,
        BigDecimal balance,
        AccountStatus status,
        Instant queriedAt) {
}
