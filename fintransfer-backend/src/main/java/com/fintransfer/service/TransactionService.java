package com.fintransfer.service;

import java.util.Optional;

import com.fintransfer.dto.request.DepositRequest;
import com.fintransfer.dto.request.ReversalRequest;
import com.fintransfer.dto.request.TransferRequest;
import com.fintransfer.dto.request.WithdrawRequest;
import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.exception.BusinessException;
import com.fintransfer.exception.InvalidRequestException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Entry point for financial operations. Intentionally NOT transactional: it orchestrates
 * validation, idempotency replay, the atomic execution ({@link TransactionExecutor}) and the recording of
 * FAILED attempts ({@link FailedTransactionRecorder}), each of which owns its own transaction.
 */
@Service
public class TransactionService {

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 100;

    private final TransactionExecutor executor;
    private final FailedTransactionRecorder failedTransactionRecorder;

    public TransactionService(TransactionExecutor executor, FailedTransactionRecorder failedTransactionRecorder) {
        this.executor = executor;
        this.failedTransactionRecorder = failedTransactionRecorder;
    }

    public TransactionResult deposit(DepositRequest request, String idempotencyKey) {
        return process(TransactionCommand.deposit(request.accountId(), request.amount(),
                normalizeKey(idempotencyKey, false), request.description()));
    }

    public TransactionResult withdraw(WithdrawRequest request, String idempotencyKey) {
        return process(TransactionCommand.withdrawal(request.accountId(), request.amount(),
                normalizeKey(idempotencyKey, false), request.description()));
    }

    /** Transfers are the operation clients most often retry after a timeout, so the key is mandatory. */
    public TransactionResult transfer(TransferRequest request, String idempotencyKey) {
        return process(TransactionCommand.transfer(request.sourceAccountId(), request.targetAccountId(),
                request.amount(), normalizeKey(idempotencyKey, true), request.description()));
    }

    /** Corrects a SUCCESS transaction by appending a compensating REVERSAL entry; the original stays untouched. */
    public TransactionResult reverse(Long transactionId, ReversalRequest request, String idempotencyKey) {
        String key = normalizeKey(idempotencyKey, false);
        String description = request == null ? null : request.description();
        return process(executor.planReversal(transactionId, key, description));
    }

    private TransactionResult process(TransactionCommand rawCommand) {
        TransactionCommand command = rawCommand.validated();

        Optional<TransactionResponse> replay = executor.findReplay(command);
        if (replay.isPresent()) {
            return new TransactionResult(replay.get(), true);
        }

        try {
            return executor.execute(command);
        } catch (BusinessException ex) {
            // The business transaction has already been rolled back here: balances are untouched.
            if (ex.isRecordable()) {
                recordFailure(command, ex);
            }
            throw ex;
        } catch (DataIntegrityViolationException ex) {
            // Concurrent requests with the same Idempotency-Key: the unique index let only one through.
            if (command.idempotencyKey() != null) {
                Optional<TransactionResponse> winner = executor.findReplay(command);
                if (winner.isPresent()) {
                    return new TransactionResult(winner.get(), true);
                }
            }
            throw ex;
        }
    }

    private void recordFailure(TransactionCommand command, BusinessException cause) {
        try {
            failedTransactionRecorder.recordFailure(command, cause);
        } catch (RuntimeException recordingError) {
            // Never hide the real business error behind a bookkeeping problem.
            log.warn("Could not store FAILED transaction record ({}): {}", cause.getCode(),
                    recordingError.getMessage());
        }
    }

    private static String normalizeKey(String key, boolean required) {
        if (key == null || key.isBlank()) {
            if (required) {
                throw new InvalidRequestException("Idempotency-Key header is required for this operation");
            }
            return null;
        }
        String trimmed = key.trim();
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new InvalidRequestException(
                    "Idempotency-Key must be at most " + MAX_IDEMPOTENCY_KEY_LENGTH + " characters");
        }
        return trimmed;
    }
}
