package com.subharjun.paymentservice.web.dto;

import com.subharjun.paymentservice.domain.Account;
import com.subharjun.paymentservice.domain.AccountStatus;
import com.subharjun.paymentservice.domain.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class AccountDtos {

    private AccountDtos() {}

    @Schema(description = "Request to open a new account")
    public record OpenAccountRequest(
            @NotBlank
            @Pattern(regexp = "^[A-Z0-9]{8,20}$", message = "must be 8-20 uppercase alphanumeric characters")
            @Schema(example = "ACC000000001")
            String accountNumber,

            @NotBlank @Size(max = 140) @Schema(example = "Subharjun Bose")
            String ownerName,

            @NotBlank
            @Pattern(regexp = "^[A-Z]{3}$", message = "must be a 3-letter ISO 4217 code")
            @Schema(example = "INR")
            String currency,

            @NotNull @DecimalMin(value = "0.00") @Digits(integer = 15, fraction = 2) @Schema(example = "5000.00")
            BigDecimal openingBalance) {}

    @Schema(description = "An account and its current balance")
    public record AccountResponse(
            UUID id,
            String accountNumber,
            String ownerName,
            String currency,
            BigDecimal balance,
            AccountStatus status,
            Instant createdAt) {

        public static AccountResponse from(Account account) {
            return new AccountResponse(
                    account.getId(),
                    account.getAccountNumber(),
                    account.getOwnerName(),
                    account.getCurrency(),
                    Money.toMajor(account.getBalanceMinor(), account.getCurrency()),
                    account.getStatus(),
                    account.getCreatedAt());
        }
    }
}
