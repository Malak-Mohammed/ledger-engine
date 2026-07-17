package com.malak.ledger.repository;

import com.malak.ledger.model.JournalEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.UUID;

@Repository
public interface JournalEntryRepository extends JpaRepository<JournalEntry, UUID> {

    @Query("""
        SELECT COALESCE(
            SUM(
                CASE 
                    WHEN (j.account.type = 'ASSET' OR j.account.type = 'EXPENSE') AND j.direction = 'DEBIT' THEN j.amount
                    WHEN (j.account.type = 'ASSET' OR j.account.type = 'EXPENSE') AND j.direction = 'CREDIT' THEN -j.amount
                    WHEN (j.account.type = 'LIABILITY' OR j.account.type = 'EQUITY' OR j.account.type = 'REVENUE') AND j.direction = 'CREDIT' THEN j.amount
                    WHEN (j.account.type = 'LIABILITY' OR j.account.type = 'EQUITY' OR j.account.type = 'REVENUE') AND j.direction = 'DEBIT' THEN -j.amount
                    ELSE 0
                END
            ), 0
        ) 
        FROM JournalEntry j 
        WHERE j.account.id = :accountId
    """)
    BigDecimal getBalanceByAccountId(@Param("accountId") UUID accountId);

    // --- ADD THIS QUERY FOR RECONCILIATION ---
    @Query("""
        SELECT COALESCE(
            SUM(
                CASE 
                    WHEN j.direction = 'DEBIT' THEN j.amount 
                    WHEN j.direction = 'CREDIT' THEN -j.amount 
                    ELSE 0 
                END
            ), 0
        ) 
        FROM JournalEntry j
    """)
    BigDecimal getSystemWideDoubleEntryDifference();
}