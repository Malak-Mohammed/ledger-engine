package com.malak.ledger.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.malak.ledger.controller.AdminOutboxController;
import com.malak.ledger.dto.TransactionEvent;
import com.malak.ledger.model.OutboxEvent;
import com.malak.ledger.repository.OutboxEventRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest
@Transactional
class OutboxDlqTest {

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private AdminOutboxController adminOutboxController;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private KafkaProducerService kafkaProducerService;

    private OutboxPublisherWorker outboxPublisherWorker;

    @BeforeEach
    void setUp() {
        MeterRegistry meterRegistry = new SimpleMeterRegistry();
        outboxPublisherWorker = new OutboxPublisherWorker(
                outboxEventRepository,
                kafkaProducerService,
                objectMapper,
                meterRegistry
        );
    }

    @Test
    @DisplayName("Should transition event to DEAD_LETTER after 3 failed attempts and recover via Admin Redrive")
    void testOutboxDlqAndAdminRedrive() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID sourceAcc = UUID.randomUUID();
        UUID targetAcc = UUID.randomUUID();

        // 1. Create TransactionEvent
        TransactionEvent txEvent = new TransactionEvent(
                eventId,
                sourceAcc,
                targetAcc,
                new BigDecimal("50.00"),
                "TRANSFER",
                Instant.now()
        );
        String payload = objectMapper.writeValueAsString(txEvent);

        // 2. Instantiate OutboxEvent using 5-arg constructor
        OutboxEvent event = new OutboxEvent(
                eventId,
                "ACCOUNT",
                sourceAcc.toString(),
                "TRANSFER_CREATED",
                payload
        );

        outboxEventRepository.saveAndFlush(event);

        // 3. Mock Kafka failure
        doThrow(new RuntimeException("Kafka Broker Unavailable"))
                .when(kafkaProducerService).publishTransactionEvent(any(TransactionEvent.class));

        // 4. Process attempts 1 & 2 -> Event stays PENDING
        outboxPublisherWorker.processOutboxEvents();
        OutboxEvent retry1 = outboxEventRepository.findById(eventId).orElseThrow();
        assertEquals(1, retry1.getRetryCount());
        assertEquals(OutboxEvent.EventStatus.PENDING, retry1.getStatus());

        outboxPublisherWorker.processOutboxEvents();
        OutboxEvent retry2 = outboxEventRepository.findById(eventId).orElseThrow();
        assertEquals(2, retry2.getRetryCount());
        assertEquals(OutboxEvent.EventStatus.PENDING, retry2.getStatus());

        // 5. Process attempt 3 -> Transition to DEAD_LETTER
        outboxPublisherWorker.processOutboxEvents();
        OutboxEvent dlqEvent = outboxEventRepository.findById(eventId).orElseThrow();
        assertEquals(3, dlqEvent.getRetryCount());
        assertEquals(OutboxEvent.EventStatus.DEAD_LETTER, dlqEvent.getStatus());
        assertNotNull(dlqEvent.getLastError());

        // 6. Admin Redrive -> Reset to PENDING
        ResponseEntity<String> response = adminOutboxController.retryDeadLetter(eventId);
        assertEquals(200, response.getStatusCode().value());

        OutboxEvent resetEvent = outboxEventRepository.findById(eventId).orElseThrow();
        assertEquals(OutboxEvent.EventStatus.PENDING, resetEvent.getStatus());
        assertEquals(0, resetEvent.getRetryCount());
        assertNull(resetEvent.getLastError());

        // 7. Fix Mock & Process -> Mark as SENT
        doNothing().when(kafkaProducerService).publishTransactionEvent(any(TransactionEvent.class));
        outboxPublisherWorker.processOutboxEvents();

        OutboxEvent sentEvent = outboxEventRepository.findById(eventId).orElseThrow();
        assertEquals(OutboxEvent.EventStatus.SENT, sentEvent.getStatus());
    }
}