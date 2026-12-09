package com.fintransfer.controller;

import java.net.URI;

import com.fintransfer.dto.request.DepositRequest;
import com.fintransfer.dto.request.ReversalRequest;
import com.fintransfer.dto.request.TransferRequest;
import com.fintransfer.dto.request.WithdrawRequest;
import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.exception.ApiErrorResponse;
import com.fintransfer.security.AccessGuard;
import com.fintransfer.service.TransactionQueryService;
import com.fintransfer.service.TransactionResult;
import com.fintransfer.service.TransactionService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.access.prepost.PostAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/transactions")
@Tag(name = "Transactions", description = "Deposit, withdraw, transfer, reversal and transaction details")
public class TransactionController {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final TransactionService transactionService;
    private final TransactionQueryService transactionQueryService;
    private final AccessGuard accessGuard;

    public TransactionController(TransactionService transactionService,
                                 TransactionQueryService transactionQueryService, AccessGuard accessGuard) {
        this.accessGuard = accessGuard;
        this.transactionService = transactionService;
        this.transactionQueryService = transactionQueryService;
    }

    @PostMapping("/deposit")
    @PreAuthorize("hasRole('CUSTOMER') and @access.ownsAccount(#request.accountId())")
    @Operation(summary = "Deposit money into an account",
            description = "Adds the amount to the account balance. Rejected if the account is INACTIVE. "
                    + "Optional Idempotency-Key header makes retries safe.")
    @ApiResponse(responseCode = "201", description = "Deposit completed (status SUCCESS)")
    @ApiResponse(responseCode = "200", description = "Repeat of an earlier request: stored result returned, "
            + "no money moved (header Idempotent-Replayed: true)")
    @ApiResponse(responseCode = "400", description = "Invalid amount or request",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Account not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "422", description = "Account is inactive (recorded as FAILED)",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public ResponseEntity<TransactionResponse> deposit(
            @Valid @RequestBody DepositRequest request,
            @Parameter(description = "Unique key chosen by the client (max 100 chars)", example = "dep-2026-0001")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey) {
        return toResponse(transactionService.deposit(request, idempotencyKey));
    }

    @PostMapping("/withdraw")
    @PreAuthorize("hasRole('CUSTOMER') and @access.ownsAccount(#request.accountId())")
    @Operation(summary = "Withdraw money from an account",
            description = "Subtracts the amount from the balance. Rejected when the balance is insufficient or "
                    + "the account is INACTIVE; the rejection is stored as a FAILED transaction and the balance "
                    + "is unchanged. Optional Idempotency-Key header makes retries safe.")
    @ApiResponse(responseCode = "201", description = "Withdrawal completed (status SUCCESS)")
    @ApiResponse(responseCode = "200", description = "Repeat of an earlier request: stored result returned")
    @ApiResponse(responseCode = "400", description = "Invalid amount or request",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Account not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "422", description = "Insufficient balance or inactive account (recorded as FAILED)",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public ResponseEntity<TransactionResponse> withdraw(
            @Valid @RequestBody WithdrawRequest request,
            @Parameter(description = "Unique key chosen by the client (max 100 chars)", example = "wd-2026-0001")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey) {
        return toResponse(transactionService.withdraw(request, idempotencyKey));
    }

    @PostMapping("/transfer")
    @PreAuthorize("hasRole('CUSTOMER') and @access.ownsAccount(#request.sourceAccountId())")
    @Operation(summary = "Transfer money between two accounts",
            description = "Atomically debits the source and credits the target. Both accounts are locked in "
                    + "ascending id order (no deadlocks). The Idempotency-Key header is REQUIRED: sending the same "
                    + "request again with the same key returns the first result and never transfers twice; "
                    + "reusing a key with different content is a 409.")
    @ApiResponse(responseCode = "201", description = "Transfer completed (status SUCCESS)")
    @ApiResponse(responseCode = "200", description = "Repeat of an earlier request: stored result returned, "
            + "no money moved (header Idempotent-Replayed: true)")
    @ApiResponse(responseCode = "400", description = "Invalid amount, same source and target, or missing key",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Account not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Idempotency-Key reused with a different request",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "422", description = "Insufficient balance or inactive account (recorded as FAILED)",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public ResponseEntity<TransactionResponse> transfer(
            @Valid @RequestBody TransferRequest request,
            @Parameter(description = "Unique key chosen by the client (max 100 chars)", required = true,
                    example = "6f1c2b1e-8a4d-4c43-9d57-2c6a9a1f0a11")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey) {
        return toResponse(transactionService.transfer(request, idempotencyKey));
    }

    @PostMapping("/{id}/reverse")
    @PreAuthorize("hasRole('MANAGER')")
    @Operation(summary = "Reverse a transaction",
            description = "Appends a compensating REVERSAL entry that moves the money back. The original record "
                    + "is never changed or deleted. Only SUCCESS transactions that are not reversals themselves "
                    + "and were not reversed before can be reversed. The reversal can fail like any other "
                    + "operation (e.g. the money is no longer there).")
    @ApiResponse(responseCode = "201", description = "Reversal completed")
    @ApiResponse(responseCode = "404", description = "Transaction not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Transaction cannot be reversed",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "422", description = "Insufficient balance or inactive account",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public ResponseEntity<TransactionResponse> reverse(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ReversalRequest request,
            @Parameter(description = "Unique key chosen by the client (max 100 chars)")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey) {
        return toResponse(transactionService.reverse(id, request, idempotencyKey));
    }

    @GetMapping("/{id}")
    @PostAuthorize("hasRole('MANAGER') or @access.involvesOwnAccount(returnObject)")
    @Operation(summary = "Get transaction details by id")
    @ApiResponse(responseCode = "404", description = "Transaction not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public TransactionResponse getById(@PathVariable Long id) {
        return accessGuard.mask(transactionQueryService.getById(id));
    }

    @GetMapping("/reference/{reference}")
    @PostAuthorize("hasRole('MANAGER') or @access.involvesOwnAccount(returnObject)")
    @Operation(summary = "Get transaction details by reference number")
    @ApiResponse(responseCode = "404", description = "Transaction not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public TransactionResponse getByReference(@PathVariable String reference) {
        return accessGuard.mask(transactionQueryService.getByReference(reference));
    }

    private ResponseEntity<TransactionResponse> toResponse(TransactionResult result) {
        TransactionResponse body = accessGuard.mask(result.transaction());
        if (result.replayed()) {
            return ResponseEntity.ok().header("Idempotent-Replayed", "true").body(body);
        }
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath().path("/api/transactions/{id}")
                .buildAndExpand(body.id()).toUri();
        return ResponseEntity.created(location).body(body);
    }
}
