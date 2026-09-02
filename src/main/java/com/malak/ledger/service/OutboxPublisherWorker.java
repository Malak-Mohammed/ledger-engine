package com.malak.ledger.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.malak.ledger.dto.TransactionEvent;
import com.malak.ledger.model.OutboxEvent;
import com.malak.ledger.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class OutboxPublisherWorker {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisherWorker.class);

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaProducerService kafkaProducerService;
    private final ObjectMapper objectMapper;

    public OutboxPublisherWorker(OutboxEventRepository outboxEventRepository,
                                 KafkaProducerService kafkaProducerService,
                                 ObjectMapper objectMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.kafkaProducerService = kafkaProducerService;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelay = 1000) // Poll every 1 second
    public void processOutboxEvents() {
        List<OutboxEvent> pendingEvents = outboxEventRepository
                .findTop50ByStatusOrderByCreatedAtAsc(OutboxEvent.EventStatus.PENDING);

        for (OutboxEvent event : pendingEvents) {
            try {
                TransactionEvent txEvent = objectMapper.readValue(event.getPayload(), TransactionEvent.class);
                kafkaProducerService.publishTransactionEvent(txEvent);

                event.setStatus(OutboxEvent.EventStatus.SENT);
                outboxEventRepository.save(event);
            } catch (Exception e) {
                log.error("Failed to publish outbox event id={}: {}", event.getId(), e.getMessage());
            }
        }
    }
}