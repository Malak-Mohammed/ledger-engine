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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("local")
public class ReconciliationServiceTest {

    @Autowired
    private ReconciliationService reconciliationService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private JournalEntryRepository journalEntryRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @BeforeEach
    void setUp() {
        journalEntryRepository.deleteAllInBatch();
        transactionRepository.deleteAllInBatch();
        accountRepository.deleteAllInBatch();
    }

    @Test
    void testAuditPassesWhenLedgerIsBalanced() {
        // Create an account
        UUID accountId = UUID.randomUUID();
        Account account = new Account(accountId, "Checking", Account.AccountType.ASSET, "USD");
        accountRepository.save(account);

        // Create a perfectly balanced transaction ($500 Debit, $500 Credit)
        Transaction tx = new Transaction();
        tx.setId(UUID.randomUUID());
        tx.setDescription("Balanced Tx");
        tx.setIdempotencyKey("audit-balanced-1");
        tx.setPostedAt(java.time.Instant.now());

        JournalEntry debit = new JournalEntry();
        debit.setId(UUID.randomUUID());
        debit.setAccount(account);
        debit.setAmount(new BigDecimal("500.00"));
        debit.setDirection(JournalEntry.EntryDirection.DEBIT);
        tx.addEntry(debit);

        UUID equityId = UUID.fromString("00000000-0000-0000-0000-000000000000");
        Account equitySystemAccount = accountRepository.save(
                new Account(equityId, "System Equity", Account.AccountType.EQUITY, "USD")
        );

        JournalEntry credit = new JournalEntry();
        credit.setId(UUID.randomUUID());
        credit.setAccount(equitySystemAccount);
        credit.setAmount(new BigDecimal("500.00"));
        credit.setDirection(JournalEntry.EntryDirection.CREDIT);
        tx.addEntry(credit);

        transactionRepository.save(tx);

        // Run audit - should PASS
        boolean auditResult = reconciliationService.performSystemAudit();
        assertTrue(auditResult, "Audit should pass because Debits - Credits == 0");
    }

    @Test
    void testAuditFailsWhenLedgerIsUnbalanced() {
        UUID accountId = UUID.randomUUID();
        Account account = new Account(accountId, "Checking", Account.AccountType.ASSET, "USD");
        accountRepository.save(account);

        // Bypass code rules by manually inserting a dirty/corrupt entry directly into the DB
        // to simulate DB drift or data corruption
        Transaction corruptTx = new Transaction();
        corruptTx.setId(UUID.randomUUID());
        corruptTx.setDescription("Corrupted Tx");
        corruptTx.setIdempotencyKey("audit-corrupt-1");
        corruptTx.setPostedAt(java.time.Instant.now());
        transactionRepository.save(corruptTx);

        JournalEntry unbalanceDebit = new JournalEntry();
        unbalanceDebit.setId(UUID.randomUUID());
        unbalanceDebit.setAccount(account);
        unbalanceDebit.setAmount(new BigDecimal("9999.00")); // Single debit of $9999
        unbalanceDebit.setDirection(JournalEntry.EntryDirection.DEBIT);
        unbalanceDebit.setTransaction(corruptTx);

        journalEntryRepository.save(unbalanceDebit); // Save manually without a matching credit!

        // Run audit - must FAIL!
        boolean auditResult = reconciliationService.performSystemAudit();
        assertFalse(auditResult, "Audit must fail because there is an orphaned debit of $9999 with no matching credit!");
    }
}