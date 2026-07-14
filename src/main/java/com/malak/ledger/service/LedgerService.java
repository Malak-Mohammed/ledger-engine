package com.malak.ledger.service;

import com.malak.ledger.domain.JournalEntry;
import com.malak.ledger.domain.Transaction;
import com.malak.ledger.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class LedgerService {

    private final TransactionRepository transactionRepository;

    public LedgerService(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    @Transactional
    public Transaction postTransaction(Transaction transaction) {
        validateTransaction(transaction);
        return transactionRepository.save(transaction);
    }

    private void validateTransaction(Transaction transaction) {
        List<JournalEntry> entries = transaction.getEntries();

        if (entries == null || entries.size() < 2) {
            throw new IllegalArgumentException("A transaction must have at least two journal entries.");
        }

        BigDecimal debitSum = BigDecimal.ZERO;
        BigDecimal creditSum = BigDecimal.ZERO;

        for (JournalEntry entry : entries) {
            if (entry.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Entry amount must be greater than zero.");
            }

            if (entry.getDirection() == JournalEntry.EntryDirection.DEBIT) {
                debitSum = debitSum.add(entry.getAmount());
            } else if (entry.getDirection() == JournalEntry.EntryDirection.CREDIT) {
                creditSum = creditSum.add(entry.getAmount());
            }
        }

        // Enforce the Golden Rule: Sum of Debits must equal Sum of Credits
        if (debitSum.compareTo(creditSum) != 0) {
            throw new IllegalArgumentException(
                    String.format("Transaction is unbalanced. Total Debits: %s, Total Credits: %s", debitSum, creditSum)
            );
        }
    }
}