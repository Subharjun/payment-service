package com.subharjun.paymentservice.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.subharjun.paymentservice.domain.Account;
import com.subharjun.paymentservice.service.TransferService;
import com.subharjun.paymentservice.web.dto.TransferDtos.TransferRequest;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The tests that justify the pessimistic locking and the unique index.
 *
 * <p>Every one of these passes trivially if you run the requests one at a time. They are the
 * difference between code that works on a developer laptop and code that survives production
 * traffic, and they are exactly the class of bug that never shows up in manual QA.
 */
class TransferConcurrencyIT extends AbstractIntegrationTest {

    @Autowired
    private TransferService transferService;

    /** Releases all threads simultaneously to maximise contention. */
    private static List<Future<?>> runConcurrently(int threads, Callable<?> task) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            CountDownLatch startGun = new CountDownLatch(1);

            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    startGun.await();
                    return task.call();
                }));
            }

            startGun.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();
            return futures;
        }
    }

    private static int countSucceeded(List<Future<?>> futures) {
        AtomicInteger succeeded = new AtomicInteger();
        for (Future<?> future : futures) {
            try {
                future.get();
                succeeded.incrementAndGet();
            } catch (Exception expected) {
                // Business rejection or lost race — both are correct outcomes here.
            }
        }
        return succeeded.get();
    }

    @Test
    @Timeout(120)
    @DisplayName("concurrent withdrawals cannot overdraw the account")
    void concurrentTransfersCannotOverdraw() throws Exception {
        // 500.00 available, ten simultaneous attempts to take 100.00 each.
        // Without SELECT ... FOR UPDATE every thread reads 500.00, every thread decides it can
        // afford 100.00, and the account ends up at -500.00.
        Account source = givenAccount("ACC000000001", 50_000L);
        Account destination = givenAccount("ACC000000002", 0L);

        AtomicInteger keySequence = new AtomicInteger();
        List<Future<?>> futures = runConcurrently(
                10,
                () -> transferService.transfer(
                        "concurrent-" + keySequence.incrementAndGet(),
                        new TransferRequest(source.getId(), destination.getId(), new BigDecimal("100.00"), "INR")));

        assertThat(countSucceeded(futures))
                .as("exactly five transfers are affordable")
                .isEqualTo(5);

        long sourceBalance =
                accountRepository.findById(source.getId()).orElseThrow().getBalanceMinor();
        long destinationBalance =
                accountRepository.findById(destination.getId()).orElseThrow().getBalanceMinor();

        assertThat(sourceBalance).as("source must never go negative").isZero();
        assertThat(destinationBalance).isEqualTo(50_000L);
        assertThat(sourceBalance + destinationBalance)
                .as("no money created or destroyed")
                .isEqualTo(50_000L);
    }

    @Test
    @Timeout(120)
    @DisplayName("concurrent requests sharing one idempotency key move money exactly once")
    void concurrentDuplicateKeysExecuteOnce() throws Exception {
        Account source = givenAccount("ACC000000001", 100_000L);
        Account destination = givenAccount("ACC000000002", 0L);
        TransferRequest request =
                new TransferRequest(source.getId(), destination.getId(), new BigDecimal("250.00"), "INR");

        // A flaky mobile connection fires the same payment twenty times at once.
        List<Future<?>> futures = runConcurrently(20, () -> transferService.transfer("same-key-for-all", request));

        assertThat(countSucceeded(futures))
                .as("every caller gets a successful response")
                .isEqualTo(20);

        assertThat(transferRepository.findAll())
                .as("but only one transfer exists")
                .hasSize(1);
        assertThat(accountRepository.findById(source.getId()).orElseThrow().getBalanceMinor())
                .as("and the customer is debited exactly once")
                .isEqualTo(75_000L);
        assertThat(ledgerEntryRepository.findAll()).hasSize(2);
    }

    @Test
    @Timeout(120)
    @DisplayName("simultaneous transfers in opposite directions do not deadlock")
    void oppositeDirectionTransfersDoNotDeadlock() throws Exception {
        // A->B and B->A at the same time. With naive "lock source then destination" ordering,
        // each transaction holds the lock the other needs and Postgres kills one on a deadlock
        // timeout. Ordering locks by UUID makes that impossible.
        Account alpha = givenAccount("ACC000000001", 100_000L);
        Account beta = givenAccount("ACC000000002", 100_000L);

        AtomicInteger sequence = new AtomicInteger();
        List<Future<?>> futures = runConcurrently(20, () -> {
            int n = sequence.incrementAndGet();
            boolean alphaToBeta = n % 2 == 0;
            Account from = alphaToBeta ? alpha : beta;
            Account to = alphaToBeta ? beta : alpha;
            return transferService.transfer(
                    "bidirectional-" + n,
                    new TransferRequest(from.getId(), to.getId(), new BigDecimal("10.00"), "INR"));
        });

        assertThat(countSucceeded(futures))
                .as("no transfer should fail — none of these is unaffordable")
                .isEqualTo(20);

        long total = accountRepository.findAll().stream()
                .mapToLong(account -> account.getBalanceMinor())
                .sum();
        assertThat(total).as("total money in the system is conserved").isEqualTo(200_000L);

        assertThat(ledgerEntryRepository.findAll().stream()
                        .mapToLong(entry -> entry.signedAmountMinor())
                        .sum())
                .as("books still balance after 20 concurrent transfers")
                .isZero();
        assertThat(ledgerEntryRepository.sumSignedAmountMinor()).isZero();
    }
}
