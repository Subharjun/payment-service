package com.subharjun.paymentservice.web;

import com.subharjun.paymentservice.domain.Account;
import com.subharjun.paymentservice.service.AccountService;
import com.subharjun.paymentservice.web.dto.AccountDtos.AccountResponse;
import com.subharjun.paymentservice.web.dto.AccountDtos.OpenAccountRequest;
import com.subharjun.paymentservice.web.dto.TransferDtos.LedgerEntryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
@Tag(name = "Accounts", description = "Open accounts, check balances, pull statements")
public class AccountController {

    private final AccountService accountService;

    @PostMapping
    @Operation(summary = "Open a new account")
    public ResponseEntity<AccountResponse> openAccount(@Valid @RequestBody OpenAccountRequest request) {
        Account account = accountService.openAccount(request);
        return ResponseEntity.created(URI.create("/api/v1/accounts/" + account.getId()))
                .body(AccountResponse.from(account));
    }

    @GetMapping("/{accountId}")
    @Operation(summary = "Fetch a single account and its balance")
    public AccountResponse getAccount(@PathVariable UUID accountId) {
        return AccountResponse.from(accountService.getAccount(accountId));
    }

    @GetMapping
    @Operation(summary = "List all accounts")
    public List<AccountResponse> listAccounts() {
        return accountService.listAccounts().stream().map(AccountResponse::from).toList();
    }

    @GetMapping("/{accountId}/statement")
    @Operation(summary = "Ledger entries for an account, newest first")
    public List<LedgerEntryResponse> getStatement(@PathVariable UUID accountId) {
        return accountService.getStatement(accountId).stream()
                .map(LedgerEntryResponse::from)
                .toList();
    }
}
