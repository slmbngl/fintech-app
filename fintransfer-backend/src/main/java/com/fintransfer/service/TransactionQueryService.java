package com.fintransfer.service;

import java.util.Set;

import com.fintransfer.dto.request.TransactionFilterRequest;
import com.fintransfer.dto.response.PageResponse;
import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.entity.FinancialTransaction;
import com.fintransfer.exception.InvalidRequestException;
import com.fintransfer.exception.ResourceNotFoundException;
import com.fintransfer.mapper.TransactionMapper;
import com.fintransfer.repository.AccountRepository;
import com.fintransfer.repository.CustomerRepository;
import com.fintransfer.repository.FinancialTransactionRepository;
import com.fintransfer.repository.TransactionSpecifications;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side: transaction details and filtered, paged, sorted history. */
@Service
@Transactional(readOnly = true)
public class TransactionQueryService {

    private static final Set<String> SORTABLE = Set.of("id", "createdAt", "amount", "type", "status");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final FinancialTransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final TransactionMapper transactionMapper;

    public TransactionQueryService(FinancialTransactionRepository transactionRepository,
                                   AccountRepository accountRepository,
                                   CustomerRepository customerRepository,
                                   TransactionMapper transactionMapper) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.transactionMapper = transactionMapper;
    }

    public TransactionResponse getById(Long id) {
        return transactionRepository.findById(id)
                .map(transactionMapper::toResponse)
                .orElseThrow(() -> ResourceNotFoundException.transaction(id));
    }

    public TransactionResponse getByReference(String reference) {
        return transactionRepository.findByReference(reference)
                .map(transactionMapper::toResponse)
                .orElseThrow(() -> ResourceNotFoundException.transactionByReference(reference));
    }

    public PageResponse<TransactionResponse> getAccountHistory(Long accountId, TransactionFilterRequest filter,
                                                               Pageable pageable) {
        if (!accountRepository.existsById(accountId)) {
            throw ResourceNotFoundException.account(accountId);
        }
        return search(TransactionSpecifications.forAccount(accountId), filter, pageable);
    }

    public PageResponse<TransactionResponse> getCustomerHistory(Long customerId, TransactionFilterRequest filter,
                                                                Pageable pageable) {
        if (!customerRepository.existsById(customerId)) {
            throw ResourceNotFoundException.customer(customerId);
        }
        return search(TransactionSpecifications.forCustomer(customerId), filter, pageable);
    }

    private PageResponse<TransactionResponse> search(Specification<FinancialTransaction> scope,
                                                     TransactionFilterRequest requestedFilter, Pageable pageable) {
        TransactionFilterRequest filter = requestedFilter == null ? TransactionFilterRequest.none() : requestedFilter;
        DateRange range = DateRange.of(filter.from(), filter.to());
        if (filter.minAmount() != null && filter.maxAmount() != null
                && filter.minAmount().compareTo(filter.maxAmount()) > 0) {
            throw new InvalidRequestException("'minAmount' must not be greater than 'maxAmount'");
        }

        Specification<FinancialTransaction> spec = scope
                .and(TransactionSpecifications.createdFrom(range.from()))
                .and(TransactionSpecifications.createdBefore(range.toExclusive()))
                .and(TransactionSpecifications.hasType(filter.type()))
                .and(TransactionSpecifications.hasStatus(filter.status()))
                .and(TransactionSpecifications.amountAtLeast(filter.minAmount()))
                .and(TransactionSpecifications.amountAtMost(filter.maxAmount()));

        Pageable safePageable = PageableSanitizer.sanitize(pageable, SORTABLE, DEFAULT_SORT);
        Page<FinancialTransaction> page = transactionRepository.findAll(spec, safePageable);
        return PageResponse.from(page.map(transactionMapper::toResponse));
    }
}
