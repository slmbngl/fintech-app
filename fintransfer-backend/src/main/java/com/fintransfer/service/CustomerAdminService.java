package com.fintransfer.service;

import java.time.Clock;
import java.util.Locale;

import com.fintransfer.dto.request.CreateCustomerRequest;
import com.fintransfer.dto.request.RegisterCustomerRequest;
import com.fintransfer.dto.request.UpdateCustomerRequest;
import com.fintransfer.dto.response.CustomerResponse;
import com.fintransfer.entity.AppUser;
import com.fintransfer.exception.DuplicateEmailException;
import com.fintransfer.repository.UserRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Back-office operations that touch both the customer record and the customer's login, in one transaction
 * (either both exist afterwards or neither). The login email always equals the customer email.
 */
@Service
public class CustomerAdminService {

    private final CustomerService customerService;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public CustomerAdminService(CustomerService customerService, UserRepository userRepository,
                                PasswordEncoder passwordEncoder, Clock clock) {
        this.customerService = customerService;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Transactional
    public CustomerResponse register(RegisterCustomerRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateEmailException(email);
        }
        CustomerResponse customer = customerService.create(new CreateCustomerRequest(
                request.firstName(), request.lastName(), request.email(), request.phone()));
        userRepository.save(AppUser.customer(customer.email(), passwordEncoder.encode(request.password()),
                customer.id(), clock.instant()));
        return customer;
    }

    @Transactional
    public CustomerResponse update(Long id, UpdateCustomerRequest request) {
        CustomerResponse customer = customerService.update(id, request);
        userRepository.findByCustomerId(id).ifPresent(user -> {
            if (!user.getEmail().equalsIgnoreCase(customer.email())) {
                if (userRepository.existsByEmailIgnoreCase(customer.email())) {
                    throw new DuplicateEmailException(customer.email());
                }
                user.changeEmail(customer.email());
            }
        });
        return customer;
    }

    /** Creates the login of a customer that has none yet (e.g. created before logins existed) or resets the password. */
    @Transactional
    public void setPassword(Long customerId, String password) {
        CustomerResponse customer = customerService.getById(customerId);   // 404 when unknown
        String hash = passwordEncoder.encode(password);
        userRepository.findByCustomerId(customerId).ifPresentOrElse(
                user -> user.changePassword(hash),
                () -> {
                    if (userRepository.existsByEmailIgnoreCase(customer.email())) {
                        throw new DuplicateEmailException(customer.email());
                    }
                    userRepository.save(AppUser.customer(customer.email(), hash, customerId, clock.instant()));
                });
    }
}
