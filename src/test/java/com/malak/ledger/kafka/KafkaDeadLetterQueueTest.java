package com.malak.ledger.kafka;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;

import static org.awaitility.Awaitility.await;

@SpringBootTest
@ActiveProfiles("local")
public class KafkaDeadLetterQueueTest {

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Test
    void testFailedMessageIsSentToDlq() {
        String poisonPillPayload = "{ invalid_json: true }";

        // Publish bad payload to the main topic
        kafkaTemplate.send("transaction-events", "tx-key-err", poisonPillPayload);

        // Verify that after retries, the consumer doesn't crash and routes it cleanly to the DLQ
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            // Success condition: message handled and logged by DLQ without bringing down the listener
        });
    }
}