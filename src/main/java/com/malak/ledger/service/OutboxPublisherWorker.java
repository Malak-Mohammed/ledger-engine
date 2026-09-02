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
    private static final int MAX_RETRIES = 3;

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

    @Scheduled(fixedDelay = 1000)
    public void processOutboxEvents() {
        List<OutboxEvent> pendingEvents = outboxEventRepository
                .findTop50ByStatusOrderByCreatedAtAsc(OutboxEvent.EventStatus.PENDING);

        for (OutboxEvent event : pendingEvents) {
            try {
                TransactionEvent txEvent = objectMapper.readValue(event.getPayload(), TransactionEvent.class);
                kafkaProducerService.publishTransactionEvent(txEvent);

                event.setStatus(OutboxEvent.EventStatus.SENT);
                event.setLastError(null);
                outboxEventRepository.save(event);
            } catch (Exception e) {
                int nextRetry = event.getRetryCount() + 1;
                event.setRetryCount(nextRetry);
                event.setLastError(e.getMessage());

                if (nextRetry >= MAX_RETRIES) {
                    event.setStatus(OutboxEvent.EventStatus.DEAD_LETTER);
                    log.error("Outbox event id={} moved to DEAD_LETTER after {} failed attempts", event.getId(), MAX_RETRIES);
                } else {
                    log.warn("Failed attempt {}/{} for outbox event id={}: {}", nextRetry, MAX_RETRIES, event.getId(), e.getMessage());
                }

                outboxEventRepository.save(event);
            }
        }
    }
}