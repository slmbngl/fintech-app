package com.fintransfer.security;

import java.util.Set;
import java.util.stream.Collectors;

import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.entity.Account;
import com.fintransfer.repository.AccountRepository;

import org.springframework.stereotype.Component;

/**
 * Ownership checks used from {@code @PreAuthorize("... @access.ownsAccount(#id)")}.
 * A customer owns only their own customer record and accounts; managers are decided by role, not here.
 * Unknown ids simply return false, so a customer cannot learn whether somebody else's id exists.
 */
@Component("access")
public class AccessGuard {

    private final AccountRepository accountRepository;

    public AccessGuard(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    public boolean ownsCustomer(Long customerId) {
        return customerId != null && CurrentUser.customerId().map(customerId::equals).orElse(false);
    }

    public boolean ownsAccount(Long accountId) {
        if (accountId == null) {
            return false;
        }
        return CurrentUser.customerId()
                .map(customerId -> accountRepository.existsByIdAndCustomerId(accountId, customerId))
                .orElse(false);
    }

    public boolean involvesOwnAccount(TransactionResponse transaction) {
        return ownsAccount(transaction.sourceAccountId()) || ownsAccount(transaction.targetAccountId());
    }

    /**
     * Removes what a customer must not learn from a transaction they are a party of: the balance
     * of the OTHER party's account after the movement. Managers see everything.
     */
    public TransactionResponse mask(TransactionResponse t) {
        if (CurrentUser.isManager()) {
            return t;
        }
        Set<Long> own = ownAccountIds();
        boolean sourceOwn = t.sourceAccountId() != null && own.contains(t.sourceAccountId());
        boolean targetOwn = t.targetAccountId() != null && own.contains(t.targetAccountId());
        return new TransactionResponse(t.id(), t.reference(), t.type(), t.status(), t.amount(),
                t.sourceAccountId(), t.targetAccountId(),
                sourceOwn ? t.sourceBalanceAfter() : null,
                targetOwn ? t.targetBalanceAfter() : null,
                t.reversalOfId(), t.idempotencyKey(), t.description(), t.failureCode(), t.failureReason(),
                t.createdAt(), t.completedAt());
    }

    private Set<Long> ownAccountIds() {
        return CurrentUser.customerId()
                .map(id -> accountRepository.findByCustomerIdOrderByIdAsc(id).stream()
                        .map(Account::getId).collect(Collectors.toSet()))
                .orElse(Set.of());
    }
}
