package com.subharjun.paymentservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.subharjun.paymentservice.domain.Transfer;
import com.subharjun.paymentservice.exception.DomainExceptions.IdempotencyConflictException;
import com.subharjun.paymentservice.exception.DomainExceptions.InvalidAmountException;
import com.subharjun.paymentservice.exception.DomainExceptions.SameAccountTransferException;
import com.subharjun.paymentservice.repository.TransferRepository;
import com.subharjun.paymentservice.web.dto.TransferDtos.TransferRequest;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    private static final String KEY = "pay-2026-08-05-abc";
    private static final UUID SOURCE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID DEST = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Mock
    private TransferExecutor transferExecutor;

    @Mock
    private TransferRepository transferRepository;

    @InjectMocks
    private TransferService transferService;

    private static TransferRequest request(BigDecimal amount) {
        return new TransferRequest(SOURCE, DEST, amount, "INR");
    }

    private static Transfer storedTransfer(long amountMinor) {
        Transfer transfer = Transfer.initiate(KEY, SOURCE, DEST, amountMinor, "INR");
        transfer.markCompleted();
        return transfer;
    }

    @Test
    @DisplayName("an unseen idempotency key executes the transfer")
    void executesNewTransfer() {
        Transfer expected = storedTransfer(25_075L);
        when(transferRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(transferExecutor.execute(KEY, SOURCE, DEST, 25_075L, "INR")).thenReturn(expected);

        Transfer result = transferService.transfer(KEY, request(new BigDecimal("250.75")));

        assertThat(result).isSameAs(expected);
        verify(transferExecutor).execute(KEY, SOURCE, DEST, 25_075L, "INR");
    }

    @Test
    @DisplayName("a repeated key returns the original result without moving money again")
    void replaysExistingTransfer() {
        Transfer original = storedTransfer(25_075L);
        when(transferRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(original));

        Transfer result = transferService.transfer(KEY, request(new BigDecimal("250.75")));

        assertThat(result).isSameAs(original);
        // The critical assertion: the customer is not charged twice.
        verifyNoInteractions(transferExecutor);
    }

    @Test
    @DisplayName("reusing a key for a different amount is rejected, not silently replayed")
    void rejectsIdempotencyKeyReuse() {
        when(transferRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(storedTransfer(25_075L)));

        assertThatThrownBy(() -> transferService.transfer(KEY, request(new BigDecimal("999.00"))))
                .isInstanceOf(IdempotencyConflictException.class)
                .hasMessageContaining(KEY);

        verifyNoInteractions(transferExecutor);
    }

    @Test
    @DisplayName("reusing a key with a different destination is rejected")
    void rejectsIdempotencyKeyReuseOnDifferentAccounts() {
        when(transferRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(storedTransfer(25_075L)));
        TransferRequest differentDestination =
                new TransferRequest(SOURCE, UUID.randomUUID(), new BigDecimal("250.75"), "INR");

        assertThatThrownBy(() -> transferService.transfer(KEY, differentDestination))
                .isInstanceOf(IdempotencyConflictException.class);
    }

    @Test
    @DisplayName("transferring to the same account is rejected before any locking happens")
    void rejectsSameAccountTransfer() {
        when(transferRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        TransferRequest sameAccount = new TransferRequest(SOURCE, SOURCE, new BigDecimal("10.00"), "INR");

        assertThatThrownBy(() -> transferService.transfer(KEY, sameAccount))
                .isInstanceOf(SameAccountTransferException.class);

        verify(transferExecutor, never()).execute(anyString(), any(), any(), anyLong(), anyString());
    }

    @Test
    @DisplayName("losing the race on a duplicate key returns the winner's transfer")
    void handlesConcurrentDuplicateKey() {
        Transfer winner = storedTransfer(25_075L);
        when(transferRepository.findByIdempotencyKey(KEY))
                .thenReturn(Optional.empty()) // our pre-check saw nothing
                .thenReturn(Optional.of(winner)); // by the time we lost, the winner had committed
        when(transferExecutor.execute(KEY, SOURCE, DEST, 25_075L, "INR"))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        Transfer result = transferService.transfer(KEY, request(new BigDecimal("250.75")));

        assertThat(result).isSameAs(winner);
    }

    @Test
    @DisplayName("a constraint violation that is not a duplicate key propagates")
    void rethrowsWhenViolationIsNotIdempotencyRelated() {
        when(transferRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(transferExecutor.execute(KEY, SOURCE, DEST, 25_075L, "INR"))
                .thenThrow(new DataIntegrityViolationException("balance check constraint violated"));

        assertThatThrownBy(() -> transferService.transfer(KEY, request(new BigDecimal("250.75"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("sub-paisa amounts are rejected as invalid rather than rounded")
    void rejectsExcessPrecision() {
        assertThatThrownBy(() -> transferService.transfer(KEY, request(new BigDecimal("10.999"))))
                .isInstanceOf(InvalidAmountException.class);
    }

    @Test
    void getTransferReturnsStoredTransfer() {
        Transfer stored = storedTransfer(500L);
        when(transferRepository.findById(stored.getId())).thenReturn(Optional.of(stored));

        assertThat(transferService.getTransfer(stored.getId())).isSameAs(stored);
    }

    @Test
    void getTransferThrowsWhenMissing() {
        UUID missing = UUID.randomUUID();
        when(transferRepository.findById(missing)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transferService.getTransfer(missing))
                .isInstanceOf(com.subharjun.paymentservice.exception.DomainExceptions.TransferNotFoundException.class);
    }
}
