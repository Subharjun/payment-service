package com.subharjun.paymentservice.service;

import com.subharjun.paymentservice.domain.Account;
import com.subharjun.paymentservice.domain.LedgerDirection;
import com.subharjun.paymentservice.domain.LedgerEntry;
import com.subharjun.paymentservice.domain.Transfer;
import com.subharjun.paymentservice.exception.DomainExceptions.AccountNotActiveException;
import com.subharjun.paymentservice.exception.DomainExceptions.AccountNotFoundException;
import com.subharjun.paymentservice.exception.DomainExceptions.CurrencyMismatchException;
import com.subharjun.paymentservice.exception.DomainExceptions.InsufficientFundsException;
import com.subharjun.paymentservice.repository.AccountRepository;
import com.subharjun.paymentservice.repository.LedgerEntryRepository;
import com.subharjun.paymentservice.repository.TransferRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Performs the actual money movement inside one database transaction.
 *
 * <p>This is a separate bean from {@link TransferService} on purpose. Spring's {@code @Transactional}
 * works through a proxy, so a method calling another method <i>on the same object</i> bypasses the
 * proxy entirely and silently runs with no transaction. Splitting the transactional work into its
 * own bean means the call goes through the proxy and the transaction is real. This is one of the
 * most common bugs in enterprise Spring codebases.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TransferExecutor {

    private final AccountRepository accountRepository;
    private final TransferRepository transferRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    @Transactional
    public Transfer execute(
            String idempotencyKey, UUID sourceId, UUID destinationId, long amountMinor, String currency) {

        // Lock both rows in a globally consistent order (lowest UUID first).
        //
        // If Alice->Bob locked Alice-then-Bob while Bob->Alice locked Bob-then-Alice, two
        // simultaneous transfers would each hold the lock the other needs and deadlock. Ordering
        // the acquisitions the same way in every transaction makes that impossible.
        boolean sourceLocksFirst = sourceId.compareTo(destinationId) < 0;
        UUID firstId = sourceLocksFirst ? sourceId : destinationId;
        UUID secondId = sourceLocksFirst ? destinationId : sourceId;

        Account first = lockAccount(firstId);
        Account second = lockAccount(secondId);

        Account source = sourceLocksFirst ? first : second;
        Account destination = sourceLocksFirst ? second : first;

        // This service moves money, it does not do FX. Mixing currencies without an agreed rate
        // would silently invent or destroy value.
        if (!source.getCurrency().equals(currency)) {
            throw new CurrencyMismatchException(source.getCurrency(), currency);
        }
        if (!destination.getCurrency().equals(currency)) {
            throw new CurrencyMismatchException(destination.getCurrency(), currency);
        }
        if (!source.getStatus().canSend()) {
            throw new AccountNotActiveException(source.getId(), "send funds while %s".formatted(source.getStatus()));
        }
        if (!destination.getStatus().canReceive()) {
            throw new AccountNotActiveException(
                    destination.getId(), "receive funds while %s".formatted(destination.getStatus()));
        }
        if (source.getBalanceMinor() < amountMinor) {
            throw new InsufficientFundsException(source.getId());
        }

        Transfer transfer = Transfer.initiate(idempotencyKey, sourceId, destinationId, amountMinor, currency);

        source.debit(amountMinor);
        destination.credit(amountMinor);
        transfer.markCompleted();

        // Transfer must be persisted before the ledger rows: they carry a FK to it.
        Transfer savedTransfer = transferRepository.saveAndFlush(transfer);

        ledgerEntryRepository.save(LedgerEntry.of(
                savedTransfer.getId(),
                source.getId(),
                LedgerDirection.DEBIT,
                amountMinor,
                currency,
                source.getBalanceMinor()));
        ledgerEntryRepository.save(LedgerEntry.of(
                savedTransfer.getId(),
                destination.getId(),
                LedgerDirection.CREDIT,
                amountMinor,
                currency,
                destination.getBalanceMinor()));

        accountRepository.save(source);
        accountRepository.save(destination);

        log.info(
                "Transfer completed transferId={} from={} to={} amountMinor={} currency={}",
                savedTransfer.getId(),
                sourceId,
                destinationId,
                amountMinor,
                currency);

        return savedTransfer;
    }

    private Account lockAccount(UUID accountId) {
        return accountRepository
                .findByIdForUpdate(accountId)
                .orElseThrow(() -> new AccountNotFoundException(accountId));
    }
}
