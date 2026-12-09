package com.fintransfer.repository;

import java.util.List;
import java.util.Optional;

import com.fintransfer.entity.Account;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, Long> {

    List<Account> findByCustomerIdOrderByIdAsc(Long customerId);

    boolean existsByIdAndCustomerId(Long id, Long customerId);

    Optional<Account> findByAccountNumber(String accountNumber);

    /**
     * Loads the account and takes a row-level write lock ({@code SELECT ... FOR UPDATE} semantics)
     * that is held until the surrounding transaction ends.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") Long id);

    /** Next value of the account number sequence; unique even under concurrent account creation. */
    @Query(value = "select nextval('account_number_seq')", nativeQuery = true)
    long nextAccountNumber();
}
