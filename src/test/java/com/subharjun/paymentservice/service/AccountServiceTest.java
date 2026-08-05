package com.subharjun.paymentservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.subharjun.paymentservice.domain.Account;
import com.subharjun.paymentservice.domain.LedgerDirection;
import com.subharjun.paymentservice.domain.LedgerEntry;
import com.subharjun.paymentservice.exception.DomainExceptions.AccountNotFoundException;
import com.subharjun.paymentservice.exception.DomainExceptions.DuplicateAccountNumberException;
import com.subharjun.paymentservice.exception.DomainExceptions.InvalidAmountException;
import com.subharjun.paymentservice.repository.AccountRepository;
import com.subharjun.paymentservice.repository.LedgerEntryRepository;
import com.subharjun.paymentservice.web.dto.AccountDtos.OpenAccountRequest;
import java.math.BigDecimal;
import java.util.List;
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
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @InjectMocks
    private AccountService accountService;

    private static OpenAccountRequest request(String amount) {
        return new OpenAccountRequest("ACC000000001", "Subharjun Bose", "INR", new BigDecimal(amount));
    }

    @Test
    @DisplayName("opens an account converting the opening balance to minor units")
    void opensAccount() {
        when(accountRepository.existsByAccountNumber("ACC000000001")).thenReturn(false);
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));

        Account account = accountService.openAccount(request("5000.00"));

        assertThat(account.getBalanceMinor()).isEqualTo(500_000L);
        assertThat(account.getCurrency()).isEqualTo("INR");
        assertThat(account.getOwnerName()).isEqualTo("Subharjun Bose");
    }

    @Test
    @DisplayName("a duplicate account number is rejected up front")
    void rejectsDuplicateAccountNumber() {
        when(accountRepository.existsByAccountNumber("ACC000000001")).thenReturn(true);

        assertThatThrownBy(() -> accountService.openAccount(request("100.00")))
                .isInstanceOf(DuplicateAccountNumberException.class);
    }

    @Test
    @DisplayName("a race that slips past the pre-check is caught by the unique index")
    void translatesConstraintViolationToDuplicate() {
        when(accountRepository.existsByAccountNumber("ACC000000001")).thenReturn(false);
        when(accountRepository.save(any(Account.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThatThrownBy(() -> accountService.openAccount(request("100.00")))
                .isInstanceOf(DuplicateAccountNumberException.class);
    }

    @Test
    void rejectsOpeningBalanceWithExcessPrecision() {
        when(accountRepository.existsByAccountNumber("ACC000000001")).thenReturn(false);

        assertThatThrownBy(() -> accountService.openAccount(request("100.005")))
                .isInstanceOf(InvalidAmountException.class);
    }

    @Test
    void getAccountReturnsAccount() {
        Account account = Account.open("ACC000000001", "Owner", "INR", 1_000L);
        when(accountRepository.findById(account.getId())).thenReturn(Optional.of(account));

        assertThat(accountService.getAccount(account.getId())).isSameAs(account);
    }

    @Test
    void getAccountThrowsWhenMissing() {
        UUID missing = UUID.randomUUID();
        when(accountRepository.findById(missing)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.getAccount(missing)).isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    void listsAccounts() {
        Account account = Account.open("ACC000000001", "Owner", "INR", 1_000L);
        when(accountRepository.findAll()).thenReturn(List.of(account));

        assertThat(accountService.listAccounts()).containsExactly(account);
    }

    @Test
    void returnsStatementForKnownAccount() {
        UUID accountId = UUID.randomUUID();
        LedgerEntry entry = LedgerEntry.of(UUID.randomUUID(), accountId, LedgerDirection.DEBIT, 500L, "INR", 9_500L);
        when(accountRepository.existsById(accountId)).thenReturn(true);
        when(ledgerEntryRepository.findByAccountIdOrderByCreatedAtDesc(accountId))
                .thenReturn(List.of(entry));

        assertThat(accountService.getStatement(accountId)).containsExactly(entry);
    }

    @Test
    void statementThrowsForUnknownAccount() {
        UUID missing = UUID.randomUUID();
        when(accountRepository.existsById(missing)).thenReturn(false);

        assertThatThrownBy(() -> accountService.getStatement(missing)).isInstanceOf(AccountNotFoundException.class);
    }
}
