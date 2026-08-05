package com.subharjun.paymentservice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One side of a double-entry pair. Append-only: ledger rows are never updated or deleted, because
 * an audit trail you can edit is not an audit trail. Corrections are made by writing a new,
 * opposing entry.
 */
@Entity
@Table(name = "ledger_entries")
@Getter
@NoArgsConstructor
public class LedgerEntry {

    @Id
    private UUID id;

    @Column(name = "transfer_id", nullable = false)
    private UUID transferId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 6)
    private LedgerDirection direction;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "balance_after_minor", nullable = false)
    private long balanceAfterMinor;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static LedgerEntry of(
            UUID transferId,
            UUID accountId,
            LedgerDirection direction,
            long amountMinor,
            String currency,
            long balanceAfterMinor) {
        LedgerEntry entry = new LedgerEntry();
        entry.id = UUID.randomUUID();
        entry.transferId = transferId;
        entry.accountId = accountId;
        entry.direction = direction;
        entry.amountMinor = amountMinor;
        entry.currency = currency;
        entry.balanceAfterMinor = balanceAfterMinor;
        entry.createdAt = Instant.now();
        return entry;
    }

    /** Signed value used to prove the ledger sums to zero. */
    public long signedAmountMinor() {
        return direction == LedgerDirection.CREDIT ? amountMinor : -amountMinor;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof LedgerEntry entry)) {
            return false;
        }
        return id != null && id.equals(entry.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
