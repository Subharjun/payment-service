package com.subharjun.paymentservice.service;

import com.subharjun.paymentservice.domain.Account;
import com.subharjun.paymentservice.domain.LedgerEntry;
import com.subharjun.paymentservice.domain.Money;
import com.subharjun.paymentservice.exception.DomainExceptions.AccountNotFoundException;
import com.subharjun.paymentservice.exception.DomainExceptions.DuplicateAccountNumberException;
import com.subharjun.paymentservice.exception.DomainExceptions.InvalidAmountException;
import com.subharjun.paymentservice.repository.AccountRepository;
import com.subharjun.paymentservice.repository.LedgerEntryRepository;
import com.subharjun.paymentservice.web.dto.AccountDtos.OpenAccountRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    @Transactional
    public Account openAccount(OpenAccountRequest request) {
        if (accountRepository.existsByAccountNumber(request.accountNumber())) {
            throw new DuplicateAccountNumberException(request.accountNumber());
        }

        long openingBalanceMinor = toMinorOrThrow(request.openingBalance(), request.currency());
        Account account =
                Account.open(request.accountNumber(), request.ownerName(), request.currency(), openingBalanceMinor);

        try {
            Account saved = accountRepository.save(account);
            log.info(
                    "Opened account accountId={} accountNumber={} currency={}",
                    saved.getId(),
                    saved.getAccountNumber(),
                    saved.getCurrency());
            return saved;
        } catch (DataIntegrityViolationException e) {
            // Another request created the same account number between our check and our insert.
            // The UNIQUE index caught it — translate to the same error the pre-check would give.
            throw new DuplicateAccountNumberException(request.accountNumber());
        }
    }

    @Transactional(readOnly = true)
    public Account getAccount(UUID accountId) {
        return accountRepository.findById(accountId).orElseThrow(() -> new AccountNotFoundException(accountId));
    }

    @Transactional(readOnly = true)
    public List<Account> listAccounts() {
        return accountRepository.findAll();
    }

    /** Statement lines for an account, newest first. */
    @Transactional(readOnly = true)
    public List<LedgerEntry> getStatement(UUID accountId) {
        if (!accountRepository.existsById(accountId)) {
            throw new AccountNotFoundException(accountId);
        }
        return ledgerEntryRepository.findByAccountIdOrderByCreatedAtDesc(accountId);
    }

    static long toMinorOrThrow(BigDecimal amount, String currency) {
        try {
            return Money.toMinor(amount, currency);
        } catch (IllegalArgumentException e) {
            throw new InvalidAmountException(e.getMessage());
        }
    }
}
