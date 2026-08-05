package com.subharjun.paymentservice.web;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private static final UUID ID = UUID.randomUUID();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    private ProblemDetail handle(PaymentException exception) {
        return handler.handlePaymentException(exception);
    }

    @Test
    @DisplayName("missing resources map to 404")
    void mapsNotFound() {
        assertThat(handle(new AccountNotFoundException(ID)).getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
        assertThat(handle(new TransferNotFoundException(ID)).getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
    }

    @Test
    @DisplayName("uniqueness clashes map to 409")
    void mapsConflict() {
        assertThat(handle(new DuplicateAccountNumberException("ACC1")).getStatus())
                .isEqualTo(HttpStatus.CONFLICT.value());
        assertThat(handle(new IdempotencyConflictException("key")).getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
    }

    @Test
    @DisplayName("valid requests refused by a business rule map to 422, not 400")
    void mapsUnprocessableContent() {
        int expected = HttpStatus.UNPROCESSABLE_CONTENT.value();

        assertThat(handle(new InsufficientFundsException(ID)).getStatus()).isEqualTo(expected);
        assertThat(handle(new AccountNotActiveException(ID, "send funds")).getStatus())
                .isEqualTo(expected);
        assertThat(handle(new CurrencyMismatchException("INR", "USD")).getStatus())
                .isEqualTo(expected);
    }

    @Test
    @DisplayName("malformed requests map to 400")
    void mapsBadRequest() {
        assertThat(handle(new SameAccountTransferException(ID)).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(handle(new InvalidAmountException("too precise")).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST.value());
    }

    @Test
    @DisplayName("every problem carries the stable machine-readable error code")
    void includesErrorCode() {
        ProblemDetail problem = handle(new InsufficientFundsException(ID));

        assertThat(problem.getProperties()).containsEntry("errorCode", "INSUFFICIENT_FUNDS");
        assertThat(problem.getProperties()).containsKey("timestamp");
    }

    @Test
    @DisplayName("the correlation id is echoed so a complaint can be traced to a log line")
    void includesCorrelationIdWhenPresent() {
        MDC.put("correlationId", "corr-123");

        assertThat(handle(new AccountNotFoundException(ID)).getProperties()).containsEntry("correlationId", "corr-123");
    }

    @Test
    void omitsCorrelationIdWhenAbsent() {
        assertThat(handle(new AccountNotFoundException(ID)).getProperties()).doesNotContainKey("correlationId");
    }

    @Test
    @DisplayName("an unexpected exception returns 500 without leaking internals")
    void hidesInternalDetail() {
        ProblemDetail problem = handler.handleUnexpected(new IllegalStateException("connection string user=admin"));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
        assertThat(problem.getDetail()).doesNotContain("admin").contains("correlationId");
    }

    @Test
    void handlesConstraintViolations() {
        ProblemDetail problem = handler.handleConstraintViolation(new ConstraintViolationException("bad", Set.of()));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problem.getProperties()).containsEntry("errorCode", "VALIDATION_FAILED");
    }

    @Test
    void handlesMissingHeader() throws NoSuchMethodException {
        var methodParameter = new org.springframework.core.MethodParameter(
                TransferControllerStub.class.getDeclaredMethod("stub", String.class), 0);
        ProblemDetail problem = handler.handleMissingHeader(
                new org.springframework.web.bind.MissingRequestHeaderException("Idempotency-Key", methodParameter));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problem.getDetail()).contains("Idempotency-Key");
    }

    @SuppressWarnings("unused")
    private static final class TransferControllerStub {
        private void stub(String idempotencyKey) {}
    }
}
