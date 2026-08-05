package com.subharjun.paymentservice.repository;

import com.subharjun.paymentservice.domain.LedgerEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    List<LedgerEntry> findByAccountIdOrderByCreatedAtDesc(UUID accountId);

    List<LedgerEntry> findByTransferId(UUID transferId);

    /**
     * The books-balance invariant. Over a correct double-entry ledger this must always return 0.
     * Exposed via a health indicator so a bug that loses money is visible in monitoring rather than
     * discovered at month-end reconciliation.
     */
    @Query("""
            select coalesce(sum(case when e.direction = com.subharjun.paymentservice.domain.LedgerDirection.CREDIT
                                     then e.amountMinor else -e.amountMinor end), 0)
            from LedgerEntry e
            """)
    long sumSignedAmountMinor();
}
