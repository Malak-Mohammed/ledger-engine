package com.malak.ledger.service;

import com.malak.ledger.dto.TransactionEvent;
import org.slf4j.Logger;         // <-- MUST BE SLF4J
import org.slf4j.LoggerFactory;  // <-- MUST BE SLF4J
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

@Service
public class KafkaConsumerService {

    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerService.class); // <-- Correct structure!

    @KafkaListener(topics = "transaction-events", groupId = "ledger-audit-group")
    public void consumeTransaction(TransactionEvent event) {
        log.info("==================================================");
        log.info("🚨 [AUDIT SYSTEM DETECTED TRANSACTION] 🚨");
        log.info("Tx ID:       {}", event.transactionId());
        log.info("Sender:      {}", event.fromAccountId());
        log.info("Receiver:    {}", event.toAccountId());
        log.info("Amount:      ${}", event.amount());
        log.info("Reference:   {}", event.reference());
        log.info("Timestamp:   {}", event.timestamp());
        log.info("==================================================");
    }
}