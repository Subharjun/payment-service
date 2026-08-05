package com.subharjun.paymentservice.web;

import com.subharjun.paymentservice.exception.DomainExceptions.AccountNotActiveException;
import com.subharjun.paymentservice.exception.DomainExceptions.AccountNotFoundException;
import com.subharjun.paymentservice.exception.DomainExceptions.CurrencyMismatchException;
import com.subharjun.paymentservice.exception.DomainExceptions.DuplicateAccountNumberException;
import com.subharjun.paymentservice.exception.DomainExceptions.IdempotencyConflictException;
import com.subharjun.paymentservice.exception.DomainExceptions.InsufficientFundsException;
import com.subharjun.paymentservice.exception.DomainExceptions.InvalidAmountException;
import com.subharjun.paymentservice.exception.DomainExceptions.PaymentException;
import com.subharjun.paymentservice.exception.DomainExceptions.SameAccountTransferException;
import com.subharjun.paymentservice.exception.DomainExceptions.TransferNotFoundException;
import jakarta.validation.ConstraintViolationException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Translates exceptions into RFC 7807 {@code application/problem+json} responses.
 *
 * <p>Every response carries a stable {@code errorCode} for client logic and the {@code
 * correlationId} so a customer complaint can be traced to the exact log line that produced it.
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    static final String CORRELATION_ID_KEY = "correlationId";

    @ExceptionHandler(PaymentException.class)
    public ProblemDetail handlePaymentException(PaymentException exception) {
        HttpStatus status = statusFor(exception);

        // 4xx are expected business outcomes, not incidents — log at INFO/WARN, never ERROR,
        // or the on-call dashboard drowns in "customer had insufficient funds".
        log.warn(
                "Business rule rejected request: code={} message={}", exception.getErrorCode(), exception.getMessage());

        return problem(status, exception.getErrorCode(), exception.getMessage());
    }

    private static HttpStatus statusFor(PaymentException exception) {
        // Java 22+ unnamed pattern variables (`_`): we match on the type and never touch the value.
        return switch (exception) {
            case AccountNotFoundException _ -> HttpStatus.NOT_FOUND;
            case TransferNotFoundException _ -> HttpStatus.NOT_FOUND;
            case DuplicateAccountNumberException _ -> HttpStatus.CONFLICT;
            case IdempotencyConflictException _ -> HttpStatus.CONFLICT;
            // 422: the request was well-formed and understood, but a business rule forbids it.
            // Distinct from 400, which means the request itself was malformed.
            case InsufficientFundsException _ -> HttpStatus.UNPROCESSABLE_CONTENT;
            case AccountNotActiveException _ -> HttpStatus.UNPROCESSABLE_CONTENT;
            case CurrencyMismatchException _ -> HttpStatus.UNPROCESSABLE_CONTENT;
            case SameAccountTransferException _ -> HttpStatus.BAD_REQUEST;
            case InvalidAmountException _ -> HttpStatus.BAD_REQUEST;
            default -> HttpStatus.BAD_REQUEST;
        };
    }

    /** Request body failed Bean Validation. Returns every field error, not just the first. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException exception) {
        Map<String, String> fieldErrors = new TreeMap<>();
        exception
                .getBindingResult()
                .getFieldErrors()
                .forEach(error -> fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage()));

        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "One or more fields are invalid");
        problem.setProperty("fieldErrors", fieldErrors);
        return problem;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException exception) {
        return problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", exception.getMessage());
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ProblemDetail handleMissingHeader(MissingRequestHeaderException exception) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "MISSING_HEADER",
                "Required header '%s' is missing".formatted(exception.getHeaderName()));
    }

    /**
     * Last line of defence. The client gets a correlation id and nothing else — stack traces and
     * SQL in an HTTP response are an information-disclosure vulnerability.
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception exception) {
        log.error("Unhandled exception", exception);
        return problem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "An unexpected error occurred. Quote the correlationId when contacting support.");
    }

    private static ProblemDetail problem(HttpStatus status, String errorCode, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());

        Map<String, Object> extras = new LinkedHashMap<>();
        extras.put("errorCode", errorCode);
        extras.put("timestamp", Instant.now().toString());

        String correlationId = MDC.get(CORRELATION_ID_KEY);
        if (correlationId != null) {
            extras.put(CORRELATION_ID_KEY, correlationId);
        }
        extras.forEach(problem::setProperty);
        return problem;
    }
}
