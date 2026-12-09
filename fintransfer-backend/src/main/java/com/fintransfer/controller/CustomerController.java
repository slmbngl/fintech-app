package com.fintransfer.controller;

import java.net.URI;
import java.util.List;

import com.fintransfer.dto.request.CreateCustomerRequest;
import com.fintransfer.dto.request.TransactionFilterRequest;
import com.fintransfer.dto.request.UpdateCustomerRequest;
import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.CustomerResponse;
import com.fintransfer.dto.response.PageResponse;
import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.exception.ApiErrorResponse;
import com.fintransfer.service.AccountService;
import com.fintransfer.service.CustomerService;
import com.fintransfer.service.TransactionQueryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/customers")
@Tag(name = "Customers", description = "Customer management")
public class CustomerController {

    private final CustomerService customerService;
    private final AccountService accountService;
    private final TransactionQueryService transactionQueryService;

    public CustomerController(CustomerService customerService, AccountService accountService,
                              TransactionQueryService transactionQueryService) {
        this.customerService = customerService;
        this.accountService = accountService;
        this.transactionQueryService = transactionQueryService;
    }

    @PostMapping
    @Operation(summary = "Create a customer",
            description = "Creates a customer. The email must be unique (case-insensitive).")
    @ApiResponse(responseCode = "201", description = "Customer created")
    @ApiResponse(responseCode = "400", description = "Validation error",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Email already in use",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public ResponseEntity<CustomerResponse> create(@Valid @RequestBody CreateCustomerRequest request) {
        CustomerResponse created = customerService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a customer", description = "Replaces the customer's editable data.")
    @ApiResponse(responseCode = "200", description = "Customer updated")
    @ApiResponse(responseCode = "404", description = "Customer not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Email already in use",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public CustomerResponse update(@PathVariable Long id, @Valid @RequestBody UpdateCustomerRequest request) {
        return customerService.update(id, request);
    }

    @GetMapping
    @Operation(summary = "List customers",
            description = "Paged list. Sortable by id, firstName, lastName, email, createdAt (e.g. sort=lastName,asc).")
    public PageResponse<CustomerResponse> list(@ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return customerService.list(pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get customer details")
    @ApiResponse(responseCode = "404", description = "Customer not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public CustomerResponse getById(@PathVariable Long id) {
        return customerService.getById(id);
    }

    @PostMapping("/{id}/accounts")
    @Operation(summary = "Open an account for the customer",
            description = "A customer can have any number of accounts. The new account is ACTIVE, has a zero "
                    + "balance and a unique account number.")
    @ApiResponse(responseCode = "201", description = "Account opened")
    @ApiResponse(responseCode = "404", description = "Customer not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public ResponseEntity<AccountResponse> openAccount(@PathVariable Long id) {
        AccountResponse account = accountService.openAccount(id);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath().path("/api/accounts/{accountId}")
                .buildAndExpand(account.id()).toUri();
        return ResponseEntity.created(location).body(account);
    }

    @GetMapping("/{id}/accounts")
    @Operation(summary = "List the customer's accounts")
    @ApiResponse(responseCode = "404", description = "Customer not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public List<AccountResponse> listAccounts(@PathVariable Long id) {
        return accountService.getAccountsOfCustomer(id);
    }

    @GetMapping("/{id}/transactions")
    @Operation(summary = "Customer transaction history",
            description = "All transactions touching any of the customer's accounts (a transfer between two of "
                    + "them is listed once). Filter by date range, type, status and amount range. "
                    + "Sortable by id, createdAt, amount, type, status; default is newest first.")
    @ApiResponse(responseCode = "404", description = "Customer not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public PageResponse<TransactionResponse> history(
            @PathVariable Long id,
            @ParameterObject TransactionFilterRequest filter,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return transactionQueryService.getCustomerHistory(id, filter, pageable);
    }
}
