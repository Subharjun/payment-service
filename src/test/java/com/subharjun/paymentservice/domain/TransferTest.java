package com.subharjun.paymentservice.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TransferTest {

    private static Transfer newTransfer() {
        return Transfer.initiate("key-1", UUID.randomUUID(), UUID.randomUUID(), 10_000L, "INR");
    }

    @Test
    @DisplayName("a new transfer starts PENDING with no completion time")
    void startsPending() {
        Transfer transfer = newTransfer();

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.PENDING);
        assertThat(transfer.getCompletedAt()).isNull();
        assertThat(transfer.getId()).isNotNull();
        assertThat(transfer.getCreatedAt()).isNotNull();
    }

    @Test
    void marksCompleted() {
        Transfer transfer = newTransfer();
        transfer.markCompleted();

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.COMPLETED);
        assertThat(transfer.getCompletedAt()).isNotNull();
        assertThat(transfer.getFailureReason()).isNull();
    }

    @Test
    @DisplayName("a failed transfer records why, for support to answer the customer")
    void marksFailedWithReason() {
        Transfer transfer = newTransfer();
        transfer.markFailed("Insufficient funds");

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FAILED);
        assertThat(transfer.getFailureReason()).isEqualTo("Insufficient funds");
        assertThat(transfer.getCompletedAt()).isNotNull();
    }

    @Test
    void equalityIsByIdOnly() {
        Transfer transfer = newTransfer();

        assertThat(transfer).isEqualTo(transfer).isNotEqualTo(newTransfer()).isNotEqualTo("not a transfer");
        assertThat(transfer.hashCode()).isEqualTo(transfer.hashCode());
    }
}
