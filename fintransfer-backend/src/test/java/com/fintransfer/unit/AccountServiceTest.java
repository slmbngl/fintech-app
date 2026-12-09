package com.fintransfer.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.entity.Account;
import com.fintransfer.enums.AccountStatus;
import com.fintransfer.exception.ResourceNotFoundException;
import com.fintransfer.mapper.AccountMapper;
import com.fintransfer.repository.AccountRepository;
import com.fintransfer.repository.CustomerRepository;
import com.fintransfer.service.AccountService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private CustomerRepository customerRepository;

    private AccountService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-15T10:00:00Z"), ZoneOffset.UTC);
        service = new AccountService(accountRepository, customerRepository, new AccountMapper(clock));
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void openAccount_createsActiveAccountWithZeroBalanceAndSequenceNumber() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(Fixtures.customer(1)));
        when(accountRepository.nextAccountNumber()).thenReturn(1_000_000_001L);

        AccountResponse account = service.openAccount(1L);

        assertThat(account.accountNumber()).isEqualTo("1000000001");
        assertThat(account.customerId()).isEqualTo(1L);
        assertThat(account.balance()).isEqualByComparingTo("0.00");
        assertThat(account.status()).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void openingTwoAccountsForOneCustomer_givesDifferentNumbers() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(Fixtures.customer(1)));
        when(accountRepository.nextAccountNumber()).thenReturn(1_000_000_001L, 1_000_000_002L);

        AccountResponse first = service.openAccount(1L);
        AccountResponse second = service.openAccount(1L);

        assertThat(first.customerId()).isEqualTo(second.customerId());
        assertThat(first.accountNumber()).isNotEqualTo(second.accountNumber());
    }

    @Test
    void openAccount_forUnknownCustomer_isNotFound() {
        assertThatThrownBy(() -> service.openAccount(404L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getAccountsOfCustomer_forUnknownCustomer_isNotFound() {
        when(customerRepository.existsById(404L)).thenReturn(false);

        assertThatThrownBy(() -> service.getAccountsOfCustomer(404L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getAccountsOfCustomer_returnsAllOfThem() {
        when(customerRepository.existsById(1L)).thenReturn(true);
        when(accountRepository.findByCustomerIdOrderByIdAsc(1L))
                .thenReturn(List.of(Fixtures.activeAccount(1, "10.00"), Fixtures.activeAccount(2, "20.00")));

        assertThat(service.getAccountsOfCustomer(1L)).extracting(AccountResponse::id).containsExactly(1L, 2L);
    }

    @Test
    void getBalance_returnsCurrentBalance() {
        when(accountRepository.findById(3L)).thenReturn(Optional.of(Fixtures.activeAccount(3, "42.50")));

        assertThat(service.getBalance(3L).balance()).isEqualByComparingTo("42.50");
    }

    @Test
    void updateStatus_deactivatesAccountUsingTheRowLock() {
        Account account = Fixtures.activeAccount(3, "42.50");
        when(accountRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(account));

        AccountResponse response = service.updateStatus(3L, AccountStatus.INACTIVE);

        assertThat(response.status()).isEqualTo(AccountStatus.INACTIVE);
        assertThat(account.isActive()).isFalse();
    }
}
