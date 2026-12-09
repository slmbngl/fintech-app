package com.fintransfer.service;

import com.fintransfer.dto.response.TransactionResponse;

/**
 * Outcome of a financial operation.
 *
 * @param transaction the stored transaction
 * @param replayed    true when the request was a repeat of an earlier one (same Idempotency-Key) and the
 *                    stored result was returned without moving any money
 */
public record TransactionResult(TransactionResponse transaction, boolean replayed) {
}
