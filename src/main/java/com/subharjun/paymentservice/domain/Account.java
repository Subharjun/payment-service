package com.subharjun.paymentservice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A customer account holding a balance in a single currency.
 *
 * <p>Note this class uses {@code @Getter}/{@code @Setter} rather than Lombok's {@code @Data}.
 * {@code @Data} generates {@code equals}/{@code hashCode} over <i>all</i> fields, which breaks for
 * JPA entities: the hash changes when a field is mutated, so an entity put into a HashSet before a
 * change can never be found again. Identity here is the primary key and nothing else.
 */
@Entity
@Table(name = "accounts")
@Getter
@Setter
@NoArgsConstructor
public class Account {

    @Id
    private UUID id;

    @Column(name = "account_number", nullable = false, unique = true, length = 20)
    private String accountNumber;

    @Column(name = "owner_name", nullable = false, length = 140)
    private String ownerName;

    @Column(nullable = false, length = 3)
    private String currency;

    /** Balance in minor units (paise / cents). Never negative — enforced in DB too. */
    @Column(name = "balance_minor", nullable = false)
    private long balanceMinor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AccountStatus status;

    /**
     * Optimistic lock. Guards against lost updates when two requests read the same account and
     * write back concurrently — the second write fails instead of silently overwriting the first.
     */
    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static Account open(String accountNumber, String ownerName, String currency, long openingBalanceMinor) {
        Account account = new Account();
        account.id = UUID.randomUUID();
        account.accountNumber = accountNumber;
        account.ownerName = ownerName;
        account.currency = currency;
        account.balanceMinor = openingBalanceMinor;
        account.status = AccountStatus.ACTIVE;
        account.createdAt = Instant.now();
        account.updatedAt = account.createdAt;
        return account;
    }

    /** Applies a debit. Caller must already hold the row lock. */
    public void debit(long amountMinor) {
        if (amountMinor <= 0) {
            throw new IllegalArgumentException("Debit amount must be positive");
        }
        if (this.balanceMinor < amountMinor) {
            throw new IllegalStateException("Insufficient funds");
        }
        this.balanceMinor -= amountMinor;
    }

    /** Applies a credit. Caller must already hold the row lock. */
    public void credit(long amountMinor) {
        if (amountMinor <= 0) {
            throw new IllegalArgumentException("Credit amount must be positive");
        }
        this.balanceMinor += amountMinor;
    }

    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Account account)) {
            return false;
        }
        return id != null && id.equals(account.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
