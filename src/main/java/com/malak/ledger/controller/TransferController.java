package com.malak.ledger.controller;

import com.malak.ledger.dto.TransferRequest;
import com.malak.ledger.service.IdempotencyService;
import com.malak.ledger.service.TransferService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;
    private final IdempotencyService idempotencyService;

    public TransferController(TransferService transferService, IdempotencyService idempotencyService) {
        this.transferService = transferService;
        this.idempotencyService = idempotencyService;
    }

    @PostMapping
    public ResponseEntity<String> executeTransfer(@RequestBody TransferRequest request) {
        String key = request.idempotencyKey();

        // 1. Attempt to claim the key in Redis
        if (!idempotencyService.tryClaim(key)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body("Conflict: A transaction with this idempotency key is already in progress or completed.");
        }

        try {
            // 2. Execute the database transaction
            transferService.executeTransfer(
                    request.fromAccountId(),
                    request.toAccountId(),
                    request.amount(),
                    request.reference(),
                    key
            );

            // 3. Mark successful in Redis
            idempotencyService.markCompleted(key);
            return ResponseEntity.ok("Transfer completed successfully.");

        } catch (Exception e) {
            // 4. If the database transaction fails (e.g. insufficient funds), release the lock so they can fix and retry
            idempotencyService.release(key);
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}