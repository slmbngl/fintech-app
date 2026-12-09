package com.fintransfer.entity;

import java.math.BigDecimal;
import java.time.Instant;

import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.enums.TransactionType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Immutable ledger entry (table {@code transactions}). Rows are append-only: they are never deleted and,
 * once they leave PENDING, never modified (enforced by a database trigger). Mistakes are corrected with a
 * REVERSAL entry that points to the original through {@code reversalOf}.
 */
@Entity
@Table(name = "transactions")
public class FinancialTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false, length = 40)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id", updatable = false)
    private Account sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_account_id", updatable = false)
    private Account targetAccount;

    @Column(name = "source_balance_after", precision = 19, scale = 2)
    private BigDecimal sourceBalanceAfter;

    @Column(name = "target_balance_after", precision = 19, scale = 2)
    private BigDecimal targetBalanceAfter;

    @Column(name = "idempotency_key", updatable = false, length = 100)
    private String idempotencyKey;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reversal_of_id", updatable = false)
    private FinancialTransaction reversalOf;

    @Column(length = 255)
    private String description;

    @Column(name = "failure_code", length = 50)
    private String failureCode;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected FinancialTransaction() {
        // JPA
    }

    public static FinancialTransaction pending(String reference, TransactionType type, BigDecimal amount,
                                               Account source, Account target, String idempotencyKey,
                                               FinancialTransaction reversalOf, String description, Instant now) {
        FinancialTransaction tx = base(reference, type, amount, source, target, idempotencyKey, reversalOf,
                description, now);
        tx.status = TransactionStatus.PENDING;
        return tx;
    }

    public static FinancialTransaction failed(String reference, TransactionType type, BigDecimal amount,
                                              Account source, Account target, String idempotencyKey,
                                              FinancialTransaction reversalOf, String description,
                                              String failureCode, String failureReason, Instant now) {
        FinancialTransaction tx = base(reference, type, amount, source, target, idempotencyKey, reversalOf,
                description, now);
        tx.status = TransactionStatus.FAILED;
        tx.failureCode = failureCode;
        tx.failureReason = truncate(failureReason, 500);
        tx.completedAt = now;
        return tx;
    }

    private static FinancialTransaction base(String reference, TransactionType type, BigDecimal amount,
                                             Account source, Account target, String idempotencyKey,
                                             FinancialTransaction reversalOf, String description, Instant now) {
        FinancialTransaction tx = new FinancialTransaction();
        tx.reference = reference;
        tx.type = type;
        tx.amount = amount;
        tx.sourceAccount = source;
        tx.targetAccount = target;
        tx.idempotencyKey = idempotencyKey;
        tx.reversalOf = reversalOf;
        tx.description = truncate(description, 255);
        tx.createdAt = now;
        return tx;
    }

    /** PENDING -> SUCCESS. Stores the resulting balances so history never needs to be recomputed. */
    public void markSuccess(BigDecimal sourceBalanceAfter, BigDecimal targetBalanceAfter, Instant now) {
        this.status = TransactionStatus.SUCCESS;
        this.sourceBalanceAfter = sourceBalanceAfter;
        this.targetBalanceAfter = targetBalanceAfter;
        this.completedAt = now;
    }

    private static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }

    public Long getId() {
        return id;
    }

    public String getReference() {
        return reference;
    }

    public TransactionType getType() {
        return type;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Account getSourceAccount() {
        return sourceAccount;
    }

    public Account getTargetAccount() {
        return targetAccount;
    }

    public BigDecimal getSourceBalanceAfter() {
        return sourceBalanceAfter;
    }

    public BigDecimal getTargetBalanceAfter() {
        return targetBalanceAfter;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public FinancialTransaction getReversalOf() {
        return reversalOf;
    }

    public String getDescription() {
        return description;
    }

    public String getFailureCode() {
        return failureCode;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
