package com.fintransfer.repository;

import java.util.Optional;

import com.fintransfer.entity.FinancialTransaction;
import com.fintransfer.enums.TransactionStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FinancialTransactionRepository
        extends JpaRepository<FinancialTransaction, Long>, JpaSpecificationExecutor<FinancialTransaction> {

    Optional<FinancialTransaction> findByReference(String reference);

    Optional<FinancialTransaction> findByIdempotencyKey(String idempotencyKey);

    /** True when the transaction already has a reversal that is not FAILED (PENDING or SUCCESS). */
    @Query("select count(t) > 0 from FinancialTransaction t "
            + "where t.reversalOf.id = :originalId and t.status <> :excluded")
    boolean existsReversalOf(@Param("originalId") Long originalId, @Param("excluded") TransactionStatus excluded);
}
