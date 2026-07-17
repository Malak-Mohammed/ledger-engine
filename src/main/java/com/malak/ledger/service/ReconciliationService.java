package com.malak.ledger.service;

import com.malak.ledger.repository.JournalEntryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);
    private final JournalEntryRepository journalEntryRepository;

    public ReconciliationService(JournalEntryRepository journalEntryRepository) {
        this.journalEntryRepository = journalEntryRepository;
    }

    /**
     * Run every hour (cron expression can be updated for production needs)
     */
    @Scheduled(cron = "0 0 * * * *")
    public boolean performSystemAudit() {
        log.info("🔍 [RECONCILIATION WORKER] Starting ledger integrity audit...");

        BigDecimal doubleEntryDifference = journalEntryRepository.getSystemWideDoubleEntryDifference();

        // In double-entry bookkeeping, Debits - Credits must be exactly 0.0000
        if (doubleEntryDifference.compareTo(BigDecimal.ZERO) != 0) {
            log.error("🚨🚨🚨 [LEDGER CORRUPTION DETECTED] 🚨🚨🚨");
            log.error("System is unbalanced! Debit/Credit difference is: ${}", doubleEntryDifference);
            log.error("Immediate manual investigation required!");
            return false;
        }

        log.info("✅ [RECONCILIATION WORKER] Audit passed. Total Ledger Debits match Credits perfectly.");
        return true;
    }
}