package com.fintransfer.service;

import java.util.Locale;
import java.util.Set;

import com.fintransfer.dto.request.CreateCustomerRequest;
import com.fintransfer.dto.request.UpdateCustomerRequest;
import com.fintransfer.dto.response.CustomerResponse;
import com.fintransfer.dto.response.PageResponse;
import com.fintransfer.entity.Customer;
import com.fintransfer.exception.DuplicateEmailException;
import com.fintransfer.exception.ResourceNotFoundException;
import com.fintransfer.mapper.CustomerMapper;
import com.fintransfer.repository.CustomerRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerService {

    private static final Set<String> SORTABLE = Set.of("id", "firstName", "lastName", "email", "createdAt");

    private final CustomerRepository customerRepository;
    private final CustomerMapper customerMapper;

    public CustomerService(CustomerRepository customerRepository, CustomerMapper customerMapper) {
        this.customerRepository = customerRepository;
        this.customerMapper = customerMapper;
    }

    @Transactional
    public CustomerResponse create(CreateCustomerRequest request) {
        String email = normalizeEmail(request.email());
        if (customerRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateEmailException(email);
        }
        Customer customer = new Customer(request.firstName().trim(), request.lastName().trim(), email,
                blankToNull(request.phone()));
        try {
            return customerMapper.toResponse(customerRepository.saveAndFlush(customer));
        } catch (DataIntegrityViolationException ex) {
            // Two concurrent requests with the same email: the unique index decides.
            throw new DuplicateEmailException(email);
        }
    }

    @Transactional
    public CustomerResponse update(Long id, UpdateCustomerRequest request) {
        Customer customer = findOrThrow(id);
        String email = normalizeEmail(request.email());
        if (customerRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
            throw new DuplicateEmailException(email);
        }
        customer.update(request.firstName().trim(), request.lastName().trim(), email, blankToNull(request.phone()));
        try {
            return customerMapper.toResponse(customerRepository.saveAndFlush(customer));
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateEmailException(email);
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<CustomerResponse> list(Pageable pageable) {
        Pageable safe = PageableSanitizer.sanitize(pageable, SORTABLE, Sort.by("id"));
        return PageResponse.from(customerRepository.findAll(safe).map(customerMapper::toResponse));
    }

    @Transactional(readOnly = true)
    public CustomerResponse getById(Long id) {
        return customerMapper.toResponse(findOrThrow(id));
    }

    private Customer findOrThrow(Long id) {
        return customerRepository.findById(id).orElseThrow(() -> ResourceNotFoundException.customer(id));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
