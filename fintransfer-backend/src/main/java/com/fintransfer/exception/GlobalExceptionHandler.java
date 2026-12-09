package com.fintransfer.exception;

import java.time.Instant;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiErrorResponse> handleBusiness(BusinessException ex, HttpServletRequest request) {
        log.debug("Business rule violation [{}]: {}", ex.getCode(), ex.getMessage());
        return build(ex.getCode(), ex.getMessage(), request, List.of());
    }

    /** Covers @Valid request bodies (MethodArgumentNotValidException) and query parameter binding errors. */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiErrorResponse> handleBind(BindException ex, HttpServletRequest request) {
        List<ApiErrorResponse.FieldViolation> violations = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ApiErrorResponse.FieldViolation(fe.getField(), fe.getDefaultMessage()))
                .toList();
        return build(ErrorCode.VALIDATION_ERROR, "Request validation failed", request, violations);
    }

    /** Thrown by @PreAuthorize / @PostAuthorize; without this handler the catch-all below would turn it into a 500. */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return build(ErrorCode.FORBIDDEN, "You are not allowed to perform this operation", request, List.of());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadable(HttpMessageNotReadableException ex,
                                                             HttpServletRequest request) {
        return build(ErrorCode.MALFORMED_REQUEST, "Malformed JSON or invalid field value in request body",
                request, List.of());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                               HttpServletRequest request) {
        return build(ErrorCode.MALFORMED_REQUEST, "Invalid value for parameter '" + ex.getName() + "'",
                request, List.of());
    }

    /** Row lock could not be acquired in time (lock_timeout) or the database aborted the transaction. */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ApiErrorResponse> handleLockFailure(PessimisticLockingFailureException ex,
                                                              HttpServletRequest request) {
        log.warn("Lock acquisition failed: {}", ex.getMessage());
        ResponseEntity<ApiErrorResponse> response = build(ErrorCode.RESOURCE_BUSY,
                "The account is busy with another operation, please retry", request, List.of());
        return ResponseEntity.status(response.getStatusCode()).header("Retry-After", "1").body(response.getBody());
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, DataIntegrityViolationException.class})
    public ResponseEntity<ApiErrorResponse> handleDataConflict(Exception ex, HttpServletRequest request) {
        log.warn("Data conflict: {}", ex.getMessage());
        return build(ErrorCode.DATA_CONFLICT, "The request conflicts with the current state of the data",
                request, List.of());
    }

    /** Standard Spring MVC errors (404, 405, 415, missing header/parameter...) keep their own status. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleAny(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse errorResponse) {
            HttpStatus status = HttpStatus.valueOf(errorResponse.getStatusCode().value());
            ErrorCode code = status.is4xxClientError() ? ErrorCode.VALIDATION_ERROR : ErrorCode.INTERNAL_ERROR;
            ApiErrorResponse body = new ApiErrorResponse(Instant.now(), status.value(), code.name(),
                    errorResponse.getBody().getDetail(), request.getRequestURI(), List.of());
            return ResponseEntity.status(status).body(body);
        }
        log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return build(ErrorCode.INTERNAL_ERROR, "An unexpected error occurred", request, List.of());
    }

    private ResponseEntity<ApiErrorResponse> build(ErrorCode code, String message, HttpServletRequest request,
                                                   List<ApiErrorResponse.FieldViolation> violations) {
        HttpStatus status = code.getHttpStatus();
        ApiErrorResponse body = new ApiErrorResponse(Instant.now(), status.value(), code.name(), message,
                request.getRequestURI(), violations);
        return ResponseEntity.status(status).body(body);
    }
}
