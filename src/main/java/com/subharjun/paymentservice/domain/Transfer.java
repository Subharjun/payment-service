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
import lombok.Setter;

/** A single money movement between two accounts. */
@Entity
@Table(name = "transfers")
@Getter
@Setter
@NoArgsConstructor
public class Transfer {

    @Id
    private UUID id;

    /**
     * Client-supplied key that makes retries safe. Backed by a UNIQUE index — the database is what
     * actually enforces exactly-once, not application code.
     */
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 64)
    private String idempotencyKey;

    @Column(name = "source_account_id", nullable = false)
    private UUID sourceAccountId;

    @Column(name = "destination_account_id", nullable = false)
    private UUID destinationAccountId;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TransferStatus status;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    public static Transfer initiate(
            String idempotencyKey, UUID sourceAccountId, UUID destinationAccountId, long amountMinor, String currency) {
        Transfer transfer = new Transfer();
        transfer.id = UUID.randomUUID();
        transfer.idempotencyKey = idempotencyKey;
        transfer.sourceAccountId = sourceAccountId;
        transfer.destinationAccountId = destinationAccountId;
        transfer.amountMinor = amountMinor;
        transfer.currency = currency;
        transfer.status = TransferStatus.PENDING;
        transfer.createdAt = Instant.now();
        return transfer;
    }

    public void markCompleted() {
        this.status = TransferStatus.COMPLETED;
        this.completedAt = Instant.now();
    }

    public void markFailed(String reason) {
        this.status = TransferStatus.FAILED;
        this.failureReason = reason;
        this.completedAt = Instant.now();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Transfer transfer)) {
            return false;
        }
        return id != null && id.equals(transfer.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
