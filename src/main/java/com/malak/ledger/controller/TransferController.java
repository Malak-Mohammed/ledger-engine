package com.malak.ledger.controller;

import com.malak.ledger.dto.TransferRequest;
import com.malak.ledger.service.TransferService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    public ResponseEntity<String> executeTransfer(@RequestBody TransferRequest request) {
        try {
            transferService.executeTransfer(
                    request.fromAccountId(),
                    request.toAccountId(),
                    request.amount(),
                    request.reference(),
                    request.idempotencyKey()
            );
            return ResponseEntity.ok("Transfer completed successfully.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}