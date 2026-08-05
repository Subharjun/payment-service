package com.subharjun.paymentservice.web.dto;

import com.subharjun.paymentservice.domain.LedgerDirection;
import com.subharjun.paymentservice.domain.LedgerEntry;
import com.subharjun.paymentservice.domain.Money;
import com.subharjun.paymentservice.domain.Transfer;
import com.subharjun.paymentservice.domain.TransferStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class TransferDtos {

    private TransferDtos() {}

    @Schema(description = "Request to move money between two accounts")
    public record TransferRequest(
            @NotNull UUID sourceAccountId,
            @NotNull UUID destinationAccountId,

            @NotNull
            @DecimalMin(value = "0.01", message = "must be greater than zero")
            @Digits(integer = 15, fraction = 2)
            @Schema(example = "250.75")
            BigDecimal amount,

            @NotBlank @Pattern(regexp = "^[A-Z]{3}$") @Schema(example = "INR")
            String currency) {}

    @Schema(description = "The outcome of a transfer")
    public record TransferResponse(
            UUID id,
            UUID sourceAccountId,
            UUID destinationAccountId,
            BigDecimal amount,
            String currency,
            TransferStatus status,
            String failureReason,
            Instant createdAt,
            Instant completedAt) {

        public static TransferResponse from(Transfer transfer) {
            return new TransferResponse(
                    transfer.getId(),
                    transfer.getSourceAccountId(),
                    transfer.getDestinationAccountId(),
                    Money.toMajor(transfer.getAmountMinor(), transfer.getCurrency()),
                    transfer.getCurrency(),
                    transfer.getStatus(),
                    transfer.getFailureReason(),
                    transfer.getCreatedAt(),
                    transfer.getCompletedAt());
        }
    }

    @Schema(description = "A single line on an account statement")
    public record LedgerEntryResponse(
            UUID id,
            UUID transferId,
            LedgerDirection direction,
            BigDecimal amount,
            String currency,
            BigDecimal balanceAfter,
            Instant createdAt) {

        public static LedgerEntryResponse from(LedgerEntry entry) {
            return new LedgerEntryResponse(
                    entry.getId(),
                    entry.getTransferId(),
                    entry.getDirection(),
                    Money.toMajor(entry.getAmountMinor(), entry.getCurrency()),
                    entry.getCurrency(),
                    Money.toMajor(entry.getBalanceAfterMinor(), entry.getCurrency()),
                    entry.getCreatedAt());
        }
    }
}
