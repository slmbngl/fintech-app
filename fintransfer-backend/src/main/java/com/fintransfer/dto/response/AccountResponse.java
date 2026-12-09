package com.fintransfer.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

import com.fintransfer.enums.AccountStatus;

public record AccountResponse(
        Long id,
        String accountNumber,
        Long customerId,
        BigDecimal balance,
        AccountStatus status,
        Instant createdAt) {
}
