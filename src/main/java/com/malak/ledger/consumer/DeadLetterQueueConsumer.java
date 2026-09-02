package com.malak.ledger.consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

@Component
public class DeadLetterQueueConsumer {

    private static final Logger log = LoggerFactory.getLogger(DeadLetterQueueConsumer.class);

    @KafkaListener(topics = "transaction-events-dlq", groupId = "ledger-dlq-group")
    public void listenToDeadLetterQueue(@Payload String failedMessage) {
        log.warn("📥 [DLQ CONSUMER] Received poison pill or failed transaction event for manual inspection: {}", failedMessage);
        // In production: store in DB for admin dashboard review or alert DevOps via Slack/PagerDuty
    }
}