package com.fintransfer.repository;

import java.math.BigDecimal;
import java.time.Instant;

import com.fintransfer.entity.Account;
import com.fintransfer.entity.FinancialTransaction;
import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.enums.TransactionType;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.springframework.data.jpa.domain.Specification;

/**
 * Composable filters for the transaction history. Every optional filter returns a specification that
 * contributes no predicate when its argument is null.
 */
public final class TransactionSpecifications {

    private TransactionSpecifications() {
    }

    /** Transactions where the account is the source or the target. LEFT joins keep deposits/withdrawals. */
    public static Specification<FinancialTransaction> forAccount(Long accountId) {
        return (root, query, cb) -> {
            Join<FinancialTransaction, Account> source = root.join("sourceAccount", JoinType.LEFT);
            Join<FinancialTransaction, Account> target = root.join("targetAccount", JoinType.LEFT);
            return cb.or(cb.equal(source.get("id"), accountId), cb.equal(target.get("id"), accountId));
        };
    }

    /** Transactions touching any account owned by the customer; a transfer between two of them appears once. */
    public static Specification<FinancialTransaction> forCustomer(Long customerId) {
        return (root, query, cb) -> {
            Join<FinancialTransaction, Account> source = root.join("sourceAccount", JoinType.LEFT);
            Join<FinancialTransaction, Account> target = root.join("targetAccount", JoinType.LEFT);

            Subquery<Long> ownedForSource = query.subquery(Long.class);
            Root<Account> sourceOwned = ownedForSource.from(Account.class);
            ownedForSource.select(sourceOwned.<Long>get("id"))
                    .where(cb.equal(sourceOwned.get("customer").get("id"), customerId));

            Subquery<Long> ownedForTarget = query.subquery(Long.class);
            Root<Account> targetOwned = ownedForTarget.from(Account.class);
            ownedForTarget.select(targetOwned.<Long>get("id"))
                    .where(cb.equal(targetOwned.get("customer").get("id"), customerId));

            return cb.or(source.get("id").in(ownedForSource), target.get("id").in(ownedForTarget));
        };
    }

    public static Specification<FinancialTransaction> createdFrom(Instant from) {
        return (root, query, cb) -> from == null ? null : cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from);
    }

    /** Exclusive upper bound. */
    public static Specification<FinancialTransaction> createdBefore(Instant toExclusive) {
        return (root, query, cb) -> toExclusive == null ? null : cb.lessThan(root.<Instant>get("createdAt"), toExclusive);
    }

    public static Specification<FinancialTransaction> hasType(TransactionType type) {
        return (root, query, cb) -> type == null ? null : cb.equal(root.get("type"), type);
    }

    public static Specification<FinancialTransaction> hasStatus(TransactionStatus status) {
        return (root, query, cb) -> status == null ? null : cb.equal(root.get("status"), status);
    }

    public static Specification<FinancialTransaction> amountAtLeast(BigDecimal min) {
        return (root, query, cb) -> min == null ? null : cb.greaterThanOrEqualTo(root.<BigDecimal>get("amount"), min);
    }

    public static Specification<FinancialTransaction> amountAtMost(BigDecimal max) {
        return (root, query, cb) -> max == null ? null : cb.lessThanOrEqualTo(root.<BigDecimal>get("amount"), max);
    }
}
