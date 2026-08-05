package com.subharjun.paymentservice.exception;

import java.util.UUID;

/**
 * Domain-specific failures. Each maps to a distinct HTTP status and a stable {@code errorCode} in
 * {@link com.subharjun.paymentservice.web.GlobalExceptionHandler}.
 *
 * <p>Stable machine-readable codes matter: client teams write logic against {@code
 * INSUFFICIENT_FUNDS}, and if that string changes their integration breaks. Human-readable messages
 * can be reworded freely; codes cannot.
 */
public final class DomainExceptions {

    private DomainExceptions() {}

    /** Base type carrying the stable error code. */
    public abstract static class PaymentException extends RuntimeException {
        private final String errorCode;

        protected PaymentException(String errorCode, String message) {
            super(message);
            this.errorCode = errorCode;
        }

        public String getErrorCode() {
            return errorCode;
        }
    }

    public static class AccountNotFoundException extends PaymentException {
        public AccountNotFoundException(UUID accountId) {
            super("ACCOUNT_NOT_FOUND", "Account %s does not exist".formatted(accountId));
        }
    }

    public static class DuplicateAccountNumberException extends PaymentException {
        public DuplicateAccountNumberException(String accountNumber) {
            super("DUPLICATE_ACCOUNT_NUMBER", "Account number %s is already in use".formatted(accountNumber));
        }
    }

    public static class TransferNotFoundException extends PaymentException {
        public TransferNotFoundException(UUID transferId) {
            super("TRANSFER_NOT_FOUND", "Transfer %s does not exist".formatted(transferId));
        }
    }

    public static class InsufficientFundsException extends PaymentException {
        public InsufficientFundsException(UUID accountId) {
            super("INSUFFICIENT_FUNDS", "Account %s has insufficient funds for this transfer".formatted(accountId));
        }
    }

    public static class AccountNotActiveException extends PaymentException {
        public AccountNotActiveException(UUID accountId, String reason) {
            super("ACCOUNT_NOT_ACTIVE", "Account %s cannot %s".formatted(accountId, reason));
        }
    }

    public static class CurrencyMismatchException extends PaymentException {
        public CurrencyMismatchException(String expected, String actual) {
            super(
                    "CURRENCY_MISMATCH",
                    "Currency mismatch: this service does not convert between %s and %s".formatted(expected, actual));
        }
    }

    public static class SameAccountTransferException extends PaymentException {
        public SameAccountTransferException(UUID accountId) {
            super("SAME_ACCOUNT_TRANSFER", "Cannot transfer from account %s to itself".formatted(accountId));
        }
    }

    /**
     * Raised when an idempotency key is reused with <i>different</i> request parameters. Replaying
     * the same key with the same body is fine and returns the original result; reusing it for a
     * different payment is a client bug we must surface loudly.
     */
    public static class IdempotencyConflictException extends PaymentException {
        public IdempotencyConflictException(String key) {
            super(
                    "IDEMPOTENCY_KEY_REUSED",
                    "Idempotency key %s was already used for a different transfer".formatted(key));
        }
    }

    public static class InvalidAmountException extends PaymentException {
        public InvalidAmountException(String message) {
            super("INVALID_AMOUNT", message);
        }
    }
}
