package com.malak.ledger.controller;

import com.malak.ledger.dto.CreateAccountRequest;
import com.malak.ledger.model.Account;
import com.malak.ledger.model.JournalEntry;
import com.malak.ledger.model.Transaction;
import com.malak.ledger.repository.AccountRepository;
import com.malak.ledger.repository.JournalEntryRepository;
import com.malak.ledger.repository.TransactionRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountRepository accountRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final TransactionRepository transactionRepository;

    public AccountController(AccountRepository accountRepository,
                             JournalEntryRepository journalEntryRepository,
                             TransactionRepository transactionRepository) {
        this.accountRepository = accountRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.transactionRepository = transactionRepository;
    }

    @PostMapping
    public ResponseEntity<Account> createAccount(@RequestBody CreateAccountRequest request) {
        UUID accountId = UUID.randomUUID();
        Account account = new Account(accountId, request.name(), request.type(), request.currency());
        Account savedAccount = accountRepository.save(account);

        // If an initial balance is provided, seed it using an Equity/Capital offset transaction
        if (request.initialBalance() != null && request.initialBalance().compareTo(BigDecimal.ZERO) > 0) {
            seedInitialBalance(savedAccount, request.initialBalance());
        }

        return ResponseEntity.ok(savedAccount);
    }

    @GetMapping("/{id}/balance")
    public ResponseEntity<BigDecimal> getBalance(@PathVariable UUID id) {
        if (!accountRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }
        BigDecimal balance = journalEntryRepository.getBalanceByAccountId(id);
        return ResponseEntity.ok(balance);
    }

    private void seedInitialBalance(Account account, BigDecimal amount) {
        Transaction tx = new Transaction();
        tx.setId(UUID.randomUUID());
        tx.setDescription("Initial Seeding");
        tx.setIdempotencyKey("seed-" + account.getId());
        tx.setPostedAt(Instant.now());

        // For an ASSET account, a DEBIT increases its balance
        JournalEntry debit = new JournalEntry();
        debit.setId(UUID.randomUUID());
        debit.setAccount(account);
        debit.setAmount(amount);
        debit.setDirection(JournalEntry.EntryDirection.DEBIT); // Changed to DEBIT to add positive funds
        tx.addEntry(debit);

        // We use system equity as the balancing entry to maintain double-entry rules
        Account equitySystemAccount = accountRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000000"))
                .orElseGet(() -> accountRepository.save(
                        new Account(UUID.fromString("00000000-0000-0000-0000-000000000000"), "System Equity", Account.AccountType.EQUITY, account.getCurrency())
                ));

        // For an EQUITY account, a CREDIT increases its balance
        JournalEntry credit = new JournalEntry();
        credit.setId(UUID.randomUUID());
        credit.setAccount(equitySystemAccount);
        credit.setAmount(amount);
        credit.setDirection(JournalEntry.EntryDirection.CREDIT); // Changed to CREDIT
        tx.addEntry(credit);

        transactionRepository.save(tx);
    }
}