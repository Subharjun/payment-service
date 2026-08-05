package com.subharjun.paymentservice.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.subharjun.paymentservice.domain.Account;
import com.subharjun.paymentservice.domain.AccountStatus;
import com.subharjun.paymentservice.domain.LedgerDirection;
import com.subharjun.paymentservice.domain.LedgerEntry;
import com.subharjun.paymentservice.domain.TransferStatus;
import com.subharjun.paymentservice.web.dto.TransferDtos.TransferRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

class TransferApiIT extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private ResultActions transfer(String idempotencyKey, TransferRequest request) throws Exception {
        return mockMvc.perform(post("/api/v1/transfers")
                .with(httpBasic(API_USER, API_PASSWORD))
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }

    private static TransferRequest request(Account from, Account to, String amount) {
        return new TransferRequest(from.getId(), to.getId(), new BigDecimal(amount), "INR");
    }

    @Test
    @DisplayName("a transfer moves money and writes a balanced pair of ledger entries")
    void executesTransfer() throws Exception {
        Account alice = givenAccount("ACC000000001", 500_000L); // 5000.00
        Account bob = givenAccount("ACC000000002", 100_000L); // 1000.00

        transfer("key-1", request(alice, bob, "250.75"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.amount").value(250.75));

        assertThat(accountRepository.findById(alice.getId()).orElseThrow().getBalanceMinor())
                .isEqualTo(474_925L); // 500000 - 25075
        assertThat(accountRepository.findById(bob.getId()).orElseThrow().getBalanceMinor())
                .isEqualTo(125_075L); // 100000 + 25075

        List<LedgerEntry> entries = ledgerEntryRepository.findAll();
        assertThat(entries).hasSize(2);
        assertThat(entries.stream()
                        .mapToLong(entry -> entry.signedAmountMinor())
                        .sum())
                .as("double-entry ledger must sum to zero")
                .isZero();
        assertThat(entries)
                .extracting(entry -> entry.getDirection())
                .containsExactlyInAnyOrder(LedgerDirection.DEBIT, LedgerDirection.CREDIT);
    }

    @Test
    @DisplayName("retrying with the same key does not move money twice")
    void isIdempotent() throws Exception {
        Account alice = givenAccount("ACC000000001", 500_000L);
        Account bob = givenAccount("ACC000000002", 100_000L);
        TransferRequest request = request(alice, bob, "100.00");

        String firstBody = transfer("key-retry", request)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        // path() rather than get(): path returns a MissingNode for an absent field,
        // whereas get() returns null and would NPE if the response shape ever changed.
        String firstId = objectMapper.readTree(firstBody).path("id").asText();

        // The customer's phone lost signal and retried three times.
        for (int i = 0; i < 3; i++) {
            transfer("key-retry", request)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").value(firstId));
        }

        assertThat(transferRepository.findAll()).hasSize(1);
        assertThat(accountRepository.findById(alice.getId()).orElseThrow().getBalanceMinor())
                .as("money must move exactly once despite four requests")
                .isEqualTo(490_000L);
        assertThat(ledgerEntryRepository.findAll()).hasSize(2);
    }

    @Test
    @DisplayName("reusing a key for a different amount is a 409, not a silent replay")
    void rejectsIdempotencyKeyReuse() throws Exception {
        Account alice = givenAccount("ACC000000001", 500_000L);
        Account bob = givenAccount("ACC000000002", 100_000L);

        transfer("key-reused", request(alice, bob, "100.00")).andExpect(status().isCreated());

        transfer("key-reused", request(alice, bob, "999.00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    @DisplayName("insufficient funds is 422 and leaves both balances untouched")
    void rejectsInsufficientFunds() throws Exception {
        Account alice = givenAccount("ACC000000001", 10_000L); // 100.00
        Account bob = givenAccount("ACC000000002", 0L);

        transfer("key-poor", request(alice, bob, "100.01"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorCode").value("INSUFFICIENT_FUNDS"));

        assertThat(accountRepository.findById(alice.getId()).orElseThrow().getBalanceMinor())
                .isEqualTo(10_000L);
        assertThat(transferRepository.findAll()).isEmpty();
        assertThat(ledgerEntryRepository.findAll()).isEmpty();
    }

    @Test
    @DisplayName("a frozen account can receive but cannot send")
    void rejectsSendFromFrozenAccount() throws Exception {
        Account alice = givenAccount("ACC000000001", 500_000L);
        Account bob = givenAccount("ACC000000002", 100_000L);
        alice.setStatus(AccountStatus.FROZEN);
        accountRepository.saveAndFlush(alice);

        transfer("key-frozen", request(alice, bob, "10.00"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));

        // ...but the frozen account can still be paid into.
        transfer("key-frozen-in", request(bob, alice, "10.00")).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("a closed account cannot receive either")
    void rejectsSendToClosedAccount() throws Exception {
        Account alice = givenAccount("ACC000000001", 500_000L);
        Account bob = givenAccount("ACC000000002", 100_000L);
        bob.setStatus(AccountStatus.CLOSED);
        accountRepository.saveAndFlush(bob);

        transfer("key-closed", request(alice, bob, "10.00"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));
    }

    @Test
    @DisplayName("this service refuses to guess an exchange rate")
    void rejectsCurrencyMismatch() throws Exception {
        Account inr = givenAccount("ACC000000001", 500_000L);
        Account usd = accountRepository.saveAndFlush(
                com.subharjun.paymentservice.domain.Account.open("ACC000000002", "Dollar Owner", "USD", 100_000L));

        transfer("key-fx", new TransferRequest(inr.getId(), usd.getId(), new BigDecimal("10.00"), "INR"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorCode").value("CURRENCY_MISMATCH"));
    }

    @Test
    void rejectsTransferToSelf() throws Exception {
        Account alice = givenAccount("ACC000000001", 500_000L);

        transfer("key-self", request(alice, alice, "10.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SAME_ACCOUNT_TRANSFER"));
    }

    @Test
    void rejectsUnknownAccount() throws Exception {
        Account alice = givenAccount("ACC000000001", 500_000L);

        transfer("key-ghost", new TransferRequest(alice.getId(), UUID.randomUUID(), new BigDecimal("10.00"), "INR"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_FOUND"));
    }

    @Test
    @DisplayName("the Idempotency-Key header is mandatory")
    void requiresIdempotencyKey() throws Exception {
        Account alice = givenAccount("ACC000000001", 500_000L);
        Account bob = givenAccount("ACC000000002", 100_000L);

        mockMvc.perform(post("/api/v1/transfers")
                        .with(httpBasic(API_USER, API_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request(alice, bob, "10.00"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MISSING_HEADER"));
    }

    @Test
    @DisplayName("sub-paisa precision is rejected rather than rounded")
    void rejectsExcessPrecision() throws Exception {
        Account alice = givenAccount("ACC000000001", 500_000L);
        Account bob = givenAccount("ACC000000002", 100_000L);

        transfer("key-precision", request(alice, bob, "10.999"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("a completed transfer is readable and appears on both statements")
    void transferAppearsOnStatements() throws Exception {
        Account alice = givenAccount("ACC000000001", 500_000L);
        Account bob = givenAccount("ACC000000002", 100_000L);

        transfer("key-statement", request(alice, bob, "75.50")).andExpect(status().isCreated());

        assertThat(ledgerEntryRepository.findByAccountIdOrderByCreatedAtDesc(alice.getId()))
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.getDirection()).isEqualTo(LedgerDirection.DEBIT);
                    assertThat(entry.getBalanceAfterMinor()).isEqualTo(492_450L);
                });

        assertThat(ledgerEntryRepository.findByAccountIdOrderByCreatedAtDesc(bob.getId()))
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.getDirection()).isEqualTo(LedgerDirection.CREDIT);
                    assertThat(entry.getBalanceAfterMinor()).isEqualTo(107_550L);
                });

        assertThat(transferRepository.findAll()).singleElement().satisfies(t -> assertThat(t.getStatus())
                .isEqualTo(TransferStatus.COMPLETED));
    }
}
