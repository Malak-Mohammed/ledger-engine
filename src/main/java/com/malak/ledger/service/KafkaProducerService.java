package com.malak.ledger.service;

import com.malak.ledger.dto.TransactionEvent;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Service
public class KafkaProducerService {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public KafkaProducerService(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publishTransactionEvent(TransactionEvent event) {
        // Change "ledger-transactions" to "transaction-events" to match the consumer!
        this.kafkaTemplate.send("transaction-events", event);
    }
}