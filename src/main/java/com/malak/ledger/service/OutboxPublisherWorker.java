package com.malak.ledger.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.malak.ledger.dto.TransactionEvent;
import com.malak.ledger.model.OutboxEvent;
import com.malak.ledger.repository.OutboxEventRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.logging.Logger;

@Service
public class OutboxPublisherWorker {

    private static final Logger log = Logger.getLogger(OutboxPublisherWorker.class.getName());

    private final OutboxEventRepository repository;
    private final KafkaProducerService kafkaProducer;
    private final ObjectMapper objectMapper;

    private final Counter dlqCounter;
    private final Timer publishTimer;

    public OutboxPublisherWorker(OutboxEventRepository repository,
                                 KafkaProducerService kafkaProducer,
                                 ObjectMapper objectMapper,
                                 MeterRegistry registry) {
        this.repository = repository;
        this.kafkaProducer = kafkaProducer;
        this.objectMapper = objectMapper;

        // Counter for DLQ Escalations
        this.dlqCounter = Counter.builder("outbox.events.dlq.total")
                .description("Total number of outbox events moved to DEAD_LETTER status")
                .register(registry);

        // Timer for Event Processing Latency
        this.publishTimer = Timer.builder("outbox.publish.latency.seconds")
                .description("Time spent attempting to publish outbox events")
                .register(registry);

        // Gauge for Queue Depth (scraped dynamically)
        Gauge.builder("outbox.queue.depth", repository, repo -> repo.countByStatus(OutboxEvent.EventStatus.PENDING))
                .description("Number of outbox events currently in PENDING state")
                .register(registry);
    }

    @Scheduled(fixedDelay = 2000)
    public void processOutboxEvents() {
        List<OutboxEvent> pendingEvents = repository.findByStatusLimit(OutboxEvent.EventStatus.PENDING, 50);

        for (OutboxEvent event : pendingEvents) {
            publishTimer.record(() -> processSingleEvent(event));
        }
    }

    private void processSingleEvent(OutboxEvent event) {
        try {
            TransactionEvent txEvent = objectMapper.readValue(event.getPayload(), TransactionEvent.class);
            kafkaProducer.publishTransactionEvent(txEvent);

            event.setStatus(OutboxEvent.EventStatus.SENT);
            event.setLastError(null);
        } catch (Exception e) {
            int newRetryCount = event.getRetryCount() + 1;
            event.setRetryCount(newRetryCount);
            event.setLastError(e.getMessage());

            if (newRetryCount >= 3) {
                event.setStatus(OutboxEvent.EventStatus.DEAD_LETTER);
                dlqCounter.increment();
                log.severe("Outbox event " + event.getId() + " transitioned to DEAD_LETTER");
            } else {
                event.setStatus(OutboxEvent.EventStatus.PENDING);
            }
        } finally {
            repository.save(event);
        }
    }
}