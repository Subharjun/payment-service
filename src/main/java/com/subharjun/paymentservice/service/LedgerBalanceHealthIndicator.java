package com.subharjun.paymentservice.service;

import com.subharjun.paymentservice.repository.LedgerEntryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Continuously asserts the books balance.
 *
 * <p>In correct double-entry bookkeeping every debit has an equal and opposite credit, so summing
 * every signed ledger entry must give exactly zero. If it ever doesn't, money has been created or
 * destroyed by a bug and this reports DOWN at {@code /actuator/health}.
 *
 * <p>This is the difference between "we found out in monitoring within 30 seconds" and "we found
 * out during month-end reconciliation three weeks later".
 */
@Component("ledgerBalance")
@RequiredArgsConstructor
public class LedgerBalanceHealthIndicator implements HealthIndicator {

    private final LedgerEntryRepository ledgerEntryRepository;

    @Override
    @Transactional(readOnly = true)
    public Health health() {
        long imbalanceMinor = ledgerEntryRepository.sumSignedAmountMinor();

        if (imbalanceMinor == 0L) {
            return Health.up().withDetail("imbalanceMinor", 0L).build();
        }

        return Health.down()
                .withDetail("imbalanceMinor", imbalanceMinor)
                .withDetail("reason", "Double-entry ledger does not sum to zero")
                .build();
    }
}
