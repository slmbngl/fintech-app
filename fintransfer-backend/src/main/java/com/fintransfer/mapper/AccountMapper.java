package com.fintransfer.mapper;

import java.time.Clock;

import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.BalanceResponse;
import com.fintransfer.entity.Account;

import org.springframework.stereotype.Component;

@Component
public class AccountMapper {

    private final Clock clock;

    public AccountMapper(Clock clock) {
        this.clock = clock;
    }

    public AccountResponse toResponse(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getCustomer().getId(),
                account.getBalance(),
                account.getStatus(),
                account.getCreatedAt());
    }

    public BalanceResponse toBalanceResponse(Account account) {
        return new BalanceResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getBalance(),
                account.getStatus(),
                clock.instant());
    }
}
