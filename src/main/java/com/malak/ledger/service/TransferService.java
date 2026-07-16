package com.malak.ledger.service;

import com.malak.ledger.model.Account;
import com.malak.ledger.model.JournalEntry;
import com.malak.ledger.model.Transaction;
import com.malak.ledger.repository.AccountRepository;
import com.malak.ledger.repository.JournalEntryRepository;
import com.malak.ledger.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Service
public class TransferService {

    private final AccountRepository accountRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final TransactionRepository transactionRepository;

    public TransferService(AccountRepository accountRepository,
                           JournalEntryRepository journalEntryRepository,
                           TransactionRepository transactionRepository) {
        this.accountRepository = accountRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.transactionRepository = transactionRepository;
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
        tx.setId(UUID.randomUUID());
        tx.setIdempotencyKey(idempotencyKey);
        tx.setDescription(reference);
        tx.setPostedAt(Instant.now());

        // 4. Create Double-Entry Journal Entries
        // To pull money FROM an ASSET account, we must CREDIT it (decrease)
        JournalEntry creditFrom = new JournalEntry();
        creditFrom.setId(UUID.randomUUID());
        creditFrom.setAccount(fromAccount);
        creditFrom.setAmount(amount);
        creditFrom.setDirection(JournalEntry.EntryDirection.CREDIT); // Changed to CREDIT to reduce source
        tx.addEntry(creditFrom);

        // To push money INTO an ASSET account, we must DEBIT it (increase)
        JournalEntry debitTo = new JournalEntry();
        debitTo.setId(UUID.randomUUID());
        debitTo.setAccount(toAccount);
        debitTo.setAmount(amount);
        debitTo.setDirection(JournalEntry.EntryDirection.DEBIT); // Changed to DEBIT to increase destination
        tx.addEntry(debitTo);

        // Saves everything cascadingly
        transactionRepository.save(tx);
    }
}