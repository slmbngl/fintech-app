package com.fintransfer.unit;

import java.math.BigDecimal;

import com.fintransfer.entity.Account;
import com.fintransfer.entity.Customer;
import com.fintransfer.enums.AccountStatus;

import org.springframework.test.util.ReflectionTestUtils;

/** Builds entities that look persisted (id, balance, status set) without a database. */
final class Fixtures {

    private Fixtures() {
    }

    static Customer customer(long id) {
        Customer customer = new Customer("Test", "User", "user" + id + "@example.com", null);
        ReflectionTestUtils.setField(customer, "id", id);
        return customer;
    }

    static Account account(long id, String balance, AccountStatus status) {
        Account account = Account.open(customer(1L), String.valueOf(1_000_000_000L + id));
        ReflectionTestUtils.setField(account, "id", id);
        ReflectionTestUtils.setField(account, "balance", new BigDecimal(balance));
        ReflectionTestUtils.setField(account, "status", status);
        return account;
    }

    static Account activeAccount(long id, String balance) {
        return account(id, balance, AccountStatus.ACTIVE);
    }
}
