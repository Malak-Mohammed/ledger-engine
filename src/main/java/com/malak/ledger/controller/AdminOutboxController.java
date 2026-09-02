package com.malak.ledger.controller;

import com.malak.ledger.model.OutboxEvent;
import com.malak.ledger.repository.OutboxEventRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin/outbox")
public class AdminOutboxController {

    private final OutboxEventRepository outboxEventRepository;

    public AdminOutboxController(OutboxEventRepository outboxEventRepository) {
        this.outboxEventRepository = outboxEventRepository;
    }

    @PostMapping("/{id}/retry")
    public ResponseEntity<String> retryDeadLetter(@PathVariable UUID id) {
        return outboxEventRepository.findById(id)
                .map(event -> {
                    if (event.getStatus() != OutboxEvent.EventStatus.DEAD_LETTER) {
                        return ResponseEntity.badRequest().body("Event is not in DEAD_LETTER status.");
                    }
                    event.setStatus(OutboxEvent.EventStatus.PENDING);
                    event.setRetryCount(0);
                    event.setLastError(null);
                    outboxEventRepository.save(event);
                    return ResponseEntity.ok("Event reset to PENDING for retry processing.");
                })
                .orElse(ResponseEntity.notFound().build());
    }
}