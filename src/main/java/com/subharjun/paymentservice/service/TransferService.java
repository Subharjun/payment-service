package com.subharjun.paymentservice.service;

import com.subharjun.paymentservice.domain.Transfer;
import com.subharjun.paymentservice.exception.DomainExceptions.IdempotencyConflictException;
import com.subharjun.paymentservice.exception.DomainExceptions.SameAccountTransferException;
import com.subharjun.paymentservice.exception.DomainExceptions.TransferNotFoundException;
import com.subharjun.paymentservice.repository.TransferRepository;
import com.subharjun.paymentservice.web.dto.TransferDtos.TransferRequest;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transfer orchestration and idempotency.
 *
 * <p>Deliberately <b>not</b> {@code @Transactional} at this level: it needs to survive the
 * constraint violation thrown when two identical requests race, and a transaction marked
 * rollback-only cannot then be used to read the winning row back.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TransferService {

    private final TransferExecutor transferExecutor;
    private final TransferRepository transferRepository;

    /**
     * Executes a transfer exactly once for a given idempotency key.
     *
     * <p>Three outcomes:
     *
     * <ul>
     *   <li>New key — the transfer runs.
     *   <li>Key already seen with the same parameters — the original result is replayed. The
     *       customer's money moves once even if their phone retried the request five times.
     *   <li>Key already seen with <i>different</i> parameters — rejected as a client bug.
     * </ul>
     */
    public Transfer transfer(String idempotencyKey, TransferRequest request) {
        long amountMinor = AccountService.toMinorOrThrow(request.amount(), request.currency());

        Optional<Transfer> existing = transferRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            log.info(
                    "Replaying transfer for idempotencyKey={} transferId={}",
                    idempotencyKey,
                    existing.get().getId());
            return assertSameRequest(existing.get(), request, amountMinor, idempotencyKey);
        }

        if (request.sourceAccountId().equals(request.destinationAccountId())) {
            throw new SameAccountTransferException(request.sourceAccountId());
        }

        try {
            return transferExecutor.execute(
                    idempotencyKey,
                    request.sourceAccountId(),
                    request.destinationAccountId(),
                    amountMinor,
                    request.currency());
        } catch (DataIntegrityViolationException e) {
            // A concurrent request with the same key committed first. The UNIQUE index rejected
            // ours, which is exactly the protection we wanted. Return the winner's result.
            return transferRepository
                    .findByIdempotencyKey(idempotencyKey)
                    .map(winner -> assertSameRequest(winner, request, amountMinor, idempotencyKey))
                    .orElseThrow(() -> e);
        }
    }

    @Transactional(readOnly = true)
    public Transfer getTransfer(UUID transferId) {
        return transferRepository.findById(transferId).orElseThrow(() -> new TransferNotFoundException(transferId));
    }

    /**
     * An idempotency key is a promise that the request is identical. If the body differs, the
     * client has a bug (usually a key generated per-session instead of per-payment) and silently
     * returning the old result would hide a genuinely lost payment.
     */
    private Transfer assertSameRequest(
            Transfer stored, TransferRequest request, long amountMinor, String idempotencyKey) {
        boolean matches = stored.getSourceAccountId().equals(request.sourceAccountId())
                && stored.getDestinationAccountId().equals(request.destinationAccountId())
                && stored.getAmountMinor() == amountMinor
                && stored.getCurrency().equals(request.currency());

        if (!matches) {
            throw new IdempotencyConflictException(idempotencyKey);
        }
        return stored;
    }
}
