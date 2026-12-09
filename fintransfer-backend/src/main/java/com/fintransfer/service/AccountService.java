package com.fintransfer.service;

import java.util.List;

import com.fintransfer.dto.response.AccountLookupResponse;
import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.BalanceResponse;
import com.fintransfer.entity.Account;
import com.fintransfer.entity.Customer;
import com.fintransfer.enums.AccountStatus;
import com.fintransfer.exception.ResourceNotFoundException;
import com.fintransfer.mapper.AccountMapper;
import com.fintransfer.repository.AccountRepository;
import com.fintransfer.repository.CustomerRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final AccountMapper accountMapper;

    public AccountService(AccountRepository accountRepository, CustomerRepository customerRepository,
                          AccountMapper accountMapper) {
        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.accountMapper = accountMapper;
    }

    /** Opens a new, ACTIVE account with zero balance and a unique number taken from a database sequence. */
    @Transactional
    public AccountResponse openAccount(Long customerId) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> ResourceNotFoundException.customer(customerId));
        String accountNumber = String.valueOf(accountRepository.nextAccountNumber());
        Account account = accountRepository.save(Account.open(customer, accountNumber));
        return accountMapper.toResponse(account);
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> getAccountsOfCustomer(Long customerId) {
        if (!customerRepository.existsById(customerId)) {
            throw ResourceNotFoundException.customer(customerId);
        }
        return accountRepository.findByCustomerIdOrderByIdAsc(customerId).stream()
                .map(accountMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public AccountResponse getById(Long accountId) {
        return accountMapper.toResponse(findOrThrow(accountId));
    }

    @Transactional(readOnly = true)
    public BalanceResponse getBalance(Long accountId) {
        return accountMapper.toBalanceResponse(findOrThrow(accountId));
    }

    /** Takes the same row lock as money movements so a status change never interleaves with one. */
    @Transactional
    public AccountResponse updateStatus(Long accountId, AccountStatus status) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> ResourceNotFoundException.account(accountId));
        account.changeStatus(status);
        return accountMapper.toResponse(account);
    }

    private Account findOrThrow(Long accountId) {
        return accountRepository.findById(accountId)
                .orElseThrow(() -> ResourceNotFoundException.account(accountId));
    }

    /** Minimal public view of an account by its number, so a customer can verify a transfer recipient. */
    @Transactional(readOnly = true)
    public AccountLookupResponse lookup(String accountNumber) {
        String number = accountNumber.trim();
        Account account = accountRepository.findByAccountNumber(number)
                .orElseThrow(() -> ResourceNotFoundException.accountByNumber(number));
        Customer owner = account.getCustomer();
        String lastInitial = owner.getLastName().isEmpty() ? "" : " " + owner.getLastName().charAt(0) + ".";
        return new AccountLookupResponse(account.getId(), account.getAccountNumber(),
                owner.getFirstName() + lastInitial, account.getStatus());
    }
}
