package com.fintransfer.exception;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Standard error body returned for every failed request")
public record ApiErrorResponse(
        Instant timestamp,
        @Schema(example = "422") int status,
        @Schema(example = "INSUFFICIENT_BALANCE") String code,
        @Schema(example = "Insufficient balance on account 1: available 10.00, requested 50.00") String message,
        @Schema(example = "/api/transactions/withdraw") String path,
        List<FieldViolation> fieldErrors) {

    public record FieldViolation(String field, String message) {
    }
}
