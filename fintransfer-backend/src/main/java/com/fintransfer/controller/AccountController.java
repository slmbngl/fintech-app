package com.fintransfer.controller;

import com.fintransfer.dto.request.TransactionFilterRequest;
import com.fintransfer.dto.request.UpdateAccountStatusRequest;
import com.fintransfer.dto.response.AccountLookupResponse;
import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.BalanceResponse;
import com.fintransfer.dto.response.PageResponse;
import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.exception.ApiErrorResponse;
import com.fintransfer.security.AccessGuard;
import com.fintransfer.service.AccountService;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/accounts")
@Tag(name = "Accounts", description = "Account management and balance")
public class AccountController {

    private final AccountService accountService;
    private final TransactionQueryService transactionQueryService;
    private final AccessGuard accessGuard;

    public AccountController(AccountService accountService, TransactionQueryService transactionQueryService,
                             AccessGuard accessGuard) {
        this.accessGuard = accessGuard;
        this.accountService = accountService;
        this.transactionQueryService = transactionQueryService;
    }

    @GetMapping("/lookup/{accountNumber}")
    @Operation(summary = "Look up an account by its number",
            description = "Any logged-in user. Returns only id, number, shortened owner name and status, so a customer "
                    + "can verify the recipient of a transfer.")
    public AccountLookupResponse lookup(@PathVariable String accountNumber) {
        return accountService.lookup(accountNumber);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('MANAGER') or @access.ownsAccount(#id)")
    @Operation(summary = "Get account details")
    @ApiResponse(responseCode = "404", description = "Account not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public AccountResponse getById(@PathVariable Long id) {
        return accountService.getById(id);
    }

    @GetMapping("/{id}/balance")
    @PreAuthorize("hasRole('MANAGER') or @access.ownsAccount(#id)")
    @Operation(summary = "Query account balance")
    @ApiResponse(responseCode = "404", description = "Account not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public BalanceResponse getBalance(@PathVariable Long id) {
        return accountService.getBalance(id);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('MANAGER')")
    @Operation(summary = "Activate or deactivate an account",
            description = "INACTIVE accounts reject every financial operation (deposit, withdraw, transfer, reversal).")
    @ApiResponse(responseCode = "404", description = "Account not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public AccountResponse updateStatus(@PathVariable Long id, @Valid @RequestBody UpdateAccountStatusRequest request) {
        return accountService.updateStatus(id, request.status());
    }

    @GetMapping("/{id}/transactions")
    @PreAuthorize("hasRole('MANAGER') or @access.ownsAccount(#id)")
    @Operation(summary = "Account transaction history",
            description = "Transactions where the account is source or target, including FAILED attempts. "
                    + "Filter by date range (UTC, inclusive), type, status and amount range. "
                    + "Sortable by id, createdAt, amount, type, status; default is newest first.")
    @ApiResponse(responseCode = "404", description = "Account not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public PageResponse<TransactionResponse> history(
            @PathVariable Long id,
            @ParameterObject TransactionFilterRequest filter,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        PageResponse<TransactionResponse> page = transactionQueryService.getAccountHistory(id, filter, pageable);
        return new PageResponse<>(page.content().stream().map(accessGuard::mask).toList(), page.page(), page.size(),
                page.totalElements(), page.totalPages(), page.first(), page.last());
    }
}
