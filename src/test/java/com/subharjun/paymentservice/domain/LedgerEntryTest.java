package com.subharjun.paymentservice.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LedgerEntryTest {

    private static LedgerEntry entry(LedgerDirection direction, long amountMinor) {
        return LedgerEntry.of(UUID.randomUUID(), UUID.randomUUID(), direction, amountMinor, "INR", 0L);
    }

    @Test
    @DisplayName("a debit is negative and a credit positive, so a matched pair sums to zero")
    void signedAmountsCancelOut() {
        LedgerEntry debit = entry(LedgerDirection.DEBIT, 25_000L);
        LedgerEntry credit = entry(LedgerDirection.CREDIT, 25_000L);

        assertThat(debit.signedAmountMinor()).isEqualTo(-25_000L);
        assertThat(credit.signedAmountMinor()).isEqualTo(25_000L);
        assertThat(debit.signedAmountMinor() + credit.signedAmountMinor()).isZero();
    }

    @Test
    void capturesBalanceSnapshot() {
        UUID transferId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        LedgerEntry ledgerEntry = LedgerEntry.of(transferId, accountId, LedgerDirection.DEBIT, 500L, "INR", 9_500L);

        assertThat(ledgerEntry.getTransferId()).isEqualTo(transferId);
        assertThat(ledgerEntry.getAccountId()).isEqualTo(accountId);
        assertThat(ledgerEntry.getBalanceAfterMinor()).isEqualTo(9_500L);
        assertThat(ledgerEntry.getCurrency()).isEqualTo("INR");
        assertThat(ledgerEntry.getCreatedAt()).isNotNull();
    }

    @Test
    void equalityIsByIdOnly() {
        LedgerEntry ledgerEntry = entry(LedgerDirection.DEBIT, 100L);

        assertThat(ledgerEntry)
                .isEqualTo(ledgerEntry)
                .isNotEqualTo(entry(LedgerDirection.DEBIT, 100L))
                .isNotEqualTo("not an entry");
        assertThat(ledgerEntry.hashCode()).isEqualTo(ledgerEntry.hashCode());
    }
}
