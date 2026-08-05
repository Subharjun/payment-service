package com.subharjun.paymentservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.subharjun.paymentservice.repository.LedgerEntryRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

@ExtendWith(MockitoExtension.class)
class LedgerBalanceHealthIndicatorTest {

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @InjectMocks
    private LedgerBalanceHealthIndicator healthIndicator;

    @Test
    @DisplayName("balanced books report UP")
    void reportsUpWhenLedgerBalances() {
        when(ledgerEntryRepository.sumSignedAmountMinor()).thenReturn(0L);

        Health health = healthIndicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("imbalanceMinor", 0L);
    }

    @Test
    @DisplayName("an imbalance reports DOWN so monitoring alerts within seconds")
    void reportsDownWhenLedgerDoesNotBalance() {
        when(ledgerEntryRepository.sumSignedAmountMinor()).thenReturn(500L);

        Health health = healthIndicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("imbalanceMinor", 500L);
        assertThat(health.getDetails()).containsKey("reason");
    }

    @Test
    @DisplayName("a negative imbalance is equally a failure")
    void reportsDownOnNegativeImbalance() {
        when(ledgerEntryRepository.sumSignedAmountMinor()).thenReturn(-250L);

        assertThat(healthIndicator.health().getStatus()).isEqualTo(Status.DOWN);
    }
}
