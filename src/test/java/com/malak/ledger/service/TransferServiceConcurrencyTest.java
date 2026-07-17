package com.malak.ledger.service;

import com.malak.ledger.model.Account;
import com.malak.ledger.model.JournalEntry;
import com.malak.ledger.model.Transaction;
import com.malak.ledger.repository.AccountRepository;
import com.malak.ledger.repository.JournalEntryRepository;
import com.malak.ledger.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("local") // Uses your local docker-compose environment
public class TransferServiceConcurrencyTest {

    @Autowired
    private TransferService transferService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private JournalEntryRepository journalEntryRepository;

    @Autowired
    private TransactionRepository transactionRepository; // Added to fix the FK constraint!

    private UUID accountAId;
    private UUID accountBId;

    @BeforeEach
    void setUp() {
        // Clear tables in reverse order of foreign key relationships
        journalEntryRepository.deleteAll();
        transactionRepository.deleteAll(); // Clean up transactions safely
        accountRepository.deleteAll();

        // Create Account A (Asset)
        accountAId = UUID.randomUUID();
        Account accountA = new Account(accountAId, "Checking Account A", Account.AccountType.ASSET, "USD");
        accountRepository.save(accountA);

        // Seed initial balance manually to keep the test environment isolated
        Transaction seedTx = new Transaction();
        seedTx.setId(UUID.randomUUID());
        seedTx.setDescription("Seed A");
        seedTx.setIdempotencyKey("seed-" + accountAId);
        seedTx.setPostedAt(java.time.Instant.now());

        JournalEntry debit = new JournalEntry();
        debit.setId(UUID.randomUUID());
        debit.setAccount(accountA);
        debit.setAmount(new BigDecimal("1000.00"));
        debit.setDirection(JournalEntry.EntryDirection.DEBIT);
        seedTx.addEntry(debit); // Associates entry with transaction

        // System Equity balancing entry
        UUID equityId = UUID.fromString("00000000-0000-0000-0000-000000000000");
        Account equitySystemAccount = accountRepository.findById(equityId)
                .orElseGet(() -> accountRepository.save(
                        new Account(equityId, "System Equity", Account.AccountType.EQUITY, "USD")
                ));

        JournalEntry credit = new JournalEntry();
        credit.setId(UUID.randomUUID());
        credit.setAccount(equitySystemAccount);
        credit.setAmount(new BigDecimal("1000.00"));
        credit.setDirection(JournalEntry.EntryDirection.CREDIT);
        seedTx.addEntry(credit); // Associates entry with transaction

        // Save parent transaction (which automatically cascades and saves debit + credit)
        transactionRepository.save(seedTx);

        // Create Account B (Asset) with $0.00
        accountBId = UUID.randomUUID();
        Account accountB = new Account(accountBId, "Savings Account B", Account.AccountType.ASSET, "USD");
        accountRepository.save(accountB);
    }

    @Test
    void testConcurrentTransfersPreventOverdraft() throws InterruptedException {
        int numberOfThreads = 8;
        BigDecimal transferAmount = new BigDecimal("150.00");

        ExecutorService executorService = Executors.newFixedThreadPool(numberOfThreads);
        CountDownLatch latch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(numberOfThreads);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        for (int i = 0; i < numberOfThreads; i++) {
            final String uniqueIdempotencyKey = "concurrent-tx-" + i;
            executorService.submit(() -> {
                try {
                    latch.await(); // Wait until released to trigger concurrently

                    transferService.executeTransfer(
                            accountAId,
                            accountBId,
                            transferAmount,
                            "Concurrent Transfer",
                            uniqueIdempotencyKey
                    );
                    successCount.incrementAndGet();
                } catch (Exception e) {
                    failureCount.incrementAndGet();
                    System.out.println("Expected rejection: " + e.getMessage());
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        latch.countDown(); // Fire all threads at once
        doneLatch.await(); // Wait for all to finish
        executorService.shutdown();

        // --- ASSERTIONS ---
        BigDecimal finalBalanceA = journalEntryRepository.getBalanceByAccountId(accountAId);
        BigDecimal finalBalanceB = journalEntryRepository.getBalanceByAccountId(accountBId);

        System.out.println("Successful transfers: " + successCount.get());
        System.out.println("Failed transfers: " + failureCount.get());
        System.out.println("Account A Final Balance: $" + finalBalanceA);
        System.out.println("Account B Final Balance: $" + finalBalanceB);

        assertEquals(6, successCount.get(), "Exactly 6 transfers should have succeeded");
        assertEquals(2, failureCount.get(), "Exactly 2 transfers should have been blocked");
        assertEquals(new BigDecimal("100.0000"), finalBalanceA, "Account A should have exactly $100 left");
        assertEquals(new BigDecimal("900.0000"), finalBalanceB, "Account B should have exactly $900 received");
    }
}