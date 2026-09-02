package com.malak.ledger.service;

import com.malak.ledger.model.Account;
import com.malak.ledger.model.JournalEntry;
import com.malak.ledger.model.OutboxEvent;
import com.malak.ledger.model.Transaction;
import com.malak.ledger.repository.AccountRepository;
import com.malak.ledger.repository.JournalEntryRepository;
import com.malak.ledger.repository.OutboxEventRepository;
import com.malak.ledger.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@SpringBootTest
@ActiveProfiles("local")
public class OutboxPatternTest {

    @Autowired
    private TransferService transferService;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private JournalEntryRepository journalEntryRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private UUID accountAId;
    private UUID accountBId;

    @BeforeEach
    void setUp() {
        outboxEventRepository.deleteAll();
        journalEntryRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();

        // Setup Account A with $500
        accountAId = UUID.randomUUID();
        Account accA = accountRepository.save(new Account(accountAId, "Acc A", Account.AccountType.ASSET, "USD"));

        Transaction seedTx = new Transaction();
        seedTx.setId(UUID.randomUUID());
        seedTx.setIdempotencyKey("seed-" + accountAId);
        seedTx.setPostedAt(java.time.Instant.now());

        JournalEntry debit = new JournalEntry();
        debit.setId(UUID.randomUUID());
        debit.setAccount(accA);
        debit.setAmount(new BigDecimal("500.00"));
        debit.setDirection(JournalEntry.EntryDirection.DEBIT);
        seedTx.addEntry(debit);

        Account equity = accountRepository.save(new Account(UUID.fromString("00000000-0000-0000-0000-000000000000"), "Equity", Account.AccountType.EQUITY, "USD"));
        JournalEntry credit = new JournalEntry();
        credit.setId(UUID.randomUUID());
        credit.setAccount(equity);
        credit.setAmount(new BigDecimal("500.00"));
        credit.setDirection(JournalEntry.EntryDirection.CREDIT);
        seedTx.addEntry(credit);

        transactionRepository.save(seedTx);

        // Setup Account B
        accountBId = UUID.randomUUID();
        accountRepository.save(new Account(accountBId, "Acc B", Account.AccountType.ASSET, "USD"));
    }

    @Test
    void testTransferCreatesOutboxEventAndWorkerProcessesIt() {
        // Execute transfer
        transferService.executeTransfer(accountAId, accountBId, new BigDecimal("100.00"), "Outbox Test", "outbox-key-1");

        // 1. Verify that the event was saved to outbox
        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertFalse(events.isEmpty(), "An outbox event should have been saved during transfer");

        // 2. Wait for OutboxPublisherWorker to pick it up and publish to Kafka (Status changes PENDING -> SENT)
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            List<OutboxEvent> processedEvents = outboxEventRepository.findAll();
            long sentCount = processedEvents.stream()
                    .filter(e -> e.getStatus() == OutboxEvent.EventStatus.SENT)
                    .count();
            assertEquals(1, sentCount, "Outbox worker should have updated event status to SENT");
        });
    }
}