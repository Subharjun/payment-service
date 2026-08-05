package com.subharjun.paymentservice.integration;

import com.subharjun.paymentservice.TestcontainersConfiguration;
import com.subharjun.paymentservice.domain.Account;
import com.subharjun.paymentservice.repository.AccountRepository;
import com.subharjun.paymentservice.repository.LedgerEntryRepository;
import com.subharjun.paymentservice.repository.TransferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base for integration tests. Boots the full Spring context against a real PostgreSQL container and
 * runs the real Flyway migrations, so the schema under test is byte-for-byte the schema that ships.
 *
 * <p>Note there is no {@code @Transactional} here. Wrapping tests in a rolled-back transaction is
 * convenient but hides exactly the bugs we care about: constraint violations that only fire at
 * COMMIT, and anything involving concurrency. We clean up explicitly instead.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    protected static final String API_USER = "test-api";
    protected static final String API_PASSWORD = "test-password";

    @Autowired
    protected AccountRepository accountRepository;

    @Autowired
    protected TransferRepository transferRepository;

    @Autowired
    protected LedgerEntryRepository ledgerEntryRepository;

    @BeforeEach
    void resetDatabase() {
        // Order matters: ledger entries and transfers hold foreign keys to accounts.
        ledgerEntryRepository.deleteAllInBatch();
        transferRepository.deleteAllInBatch();
        accountRepository.deleteAllInBatch();
    }

    protected Account givenAccount(String accountNumber, long balanceMinor) {
        return accountRepository.saveAndFlush(
                Account.open(accountNumber, "Owner " + accountNumber, "INR", balanceMinor));
    }
}
