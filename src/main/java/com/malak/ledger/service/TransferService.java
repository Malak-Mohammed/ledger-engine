package com.malak.ledger.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.malak.ledger.dto.TransactionEvent;
import com.malak.ledger.model.Account;
import com.malak.ledger.model.JournalEntry;
import com.malak.ledger.model.OutboxEvent;
import com.malak.ledger.model.Transaction;
import com.malak.ledger.repository.AccountRepository;
import com.malak.ledger.repository.JournalEntryRepository;
import com.malak.ledger.repository.OutboxEventRepository;
import com.malak.ledger.repository.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Service
public class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);

    private final AccountRepository accountRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final TransactionRepository transactionRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public TransferService(AccountRepository accountRepository,
                           JournalEntryRepository journalEntryRepository,
                           TransactionRepository transactionRepository,
                           OutboxEventRepository outboxEventRepository,
                           ObjectMapper objectMapper) {
        this.accountRepository = accountRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.transactionRepository = transactionRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void executeTransfer(UUID fromAccountId, UUID toAccountId, BigDecimal amount, String reference, String idempotencyKey) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Transfer amount must be positive");
        }

        // 1. Acquire Pessimistic Locks ordered by ID to prevent deadlocks
        UUID firstLockId = fromAccountId.compareTo(toAccountId) < 0 ? fromAccountId : toAccountId;
        UUID secondLockId = firstLockId.equals(fromAccountId) ? toAccountId : fromAccountId;

        Account firstAccount = accountRepository.findByIdForUpdate(firstLockId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found: " + firstLockId));
        Account secondAccount = accountRepository.findByIdForUpdate(secondLockId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found: " + secondLockId));

        Account fromAccount = fromAccountId.equals(firstAccount.getId()) ? firstAccount : secondAccount;
        Account toAccount = toAccountId.equals(firstAccount.getId()) ? firstAccount : secondAccount;

        // 2. Aggregate current balance for the source account
        BigDecimal sourceBalance = journalEntryRepository.getBalanceByAccountId(fromAccountId);
        if (sourceBalance.compareTo(amount) < 0) {
            throw new IllegalStateException("Insufficient funds");
        }

        // 3. Create the Transaction Envelope
        Transaction tx = new Transaction();
        UUID txId = UUID.randomUUID();
        tx.setId(txId);
        tx.setIdempotencyKey(idempotencyKey);
        tx.setDescription(reference);
        tx.setPostedAt(Instant.now());

        // 4. Create Double-Entry Journal Entries
        // Credit the source (fromAccount) to DECREASE its balance
        JournalEntry credit = new JournalEntry();
        credit.setId(UUID.randomUUID());
        credit.setAccount(fromAccount);
        credit.setAmount(amount);
        credit.setDirection(JournalEntry.EntryDirection.CREDIT);
        tx.addEntry(credit);

        // Debit the destination (toAccount) to INCREASE its balance
        JournalEntry debit = new JournalEntry();
        debit.setId(UUID.randomUUID());
        debit.setAccount(toAccount);
        debit.setAmount(amount);
        debit.setDirection(JournalEntry.EntryDirection.DEBIT);
        tx.addEntry(debit);

        // Saves everything cascadingly
        transactionRepository.save(tx);

        // 5. Transactional Outbox: Persist event inside the same DB transaction
        try {
            TransactionEvent event = new TransactionEvent(
                    txId,
                    fromAccountId,
                    toAccountId,
                    amount,
                    reference,
                    tx.getPostedAt()
            );

            String payloadJson = objectMapper.writeValueAsString(event);
            OutboxEvent outboxEvent = new OutboxEvent(
                    UUID.randomUUID(),
                    "Transaction",
                    txId.toString(),
                    "TRANSACTION_CREATED",
                    payloadJson
            );

            outboxEventRepository.save(outboxEvent);
        } catch (Exception e) {
            log.error("Failed to write outbox event for txId={}: {}", txId, e.getMessage(), e);
            throw new IllegalStateException("Failed to serialize transaction event for outbox", e);
        }
    }
}