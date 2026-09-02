package com.malak.ledger.controller;

import com.malak.ledger.dto.TransferRequest;
import com.malak.ledger.service.IdempotencyService;
import com.malak.ledger.service.TransferService;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.Refill;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;
    private final IdempotencyService idempotencyService;
    private final LettuceBasedProxyManager<byte[]> proxyManager;

    public TransferController(TransferService transferService,
                              IdempotencyService idempotencyService,
                              LettuceBasedProxyManager<byte[]> proxyManager) {
        this.transferService = transferService;
        this.idempotencyService = idempotencyService;
        this.proxyManager = proxyManager;
    }

    @PostMapping
    public ResponseEntity<String> executeTransfer(@RequestBody TransferRequest request) {

        // 1. Rate Limiting Check (e.g., limit per source account)
        String accountId = request.fromAccountId().toString();
        byte[] bucketKey = ("rate_limit:" + accountId).getBytes();

        // Bandwidth: Allow up to 10 requests per minute per account
        Bandwidth limit = Bandwidth.classic(10, Refill.greedy(10, Duration.ofMinutes(1)));
        Bucket bucket = proxyManager.builder().build(bucketKey, () ->
                BucketConfiguration.builder().addLimit(limit).build());

        if (!bucket.tryConsume(1)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body("Rate limit exceeded: Too many transfer requests. Please try again in 1 minute.");
        }

        // 2. Attempt to claim the idempotency key in Redis
        String key = request.idempotencyKey();

        if (!idempotencyService.tryClaim(key)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body("Conflict: A transaction with this idempotency key is already in progress or completed.");
        }

        try {
            // 3. Execute the database transaction
            transferService.executeTransfer(
                    request.fromAccountId(),
                    request.toAccountId(),
                    request.amount(),
                    request.reference(),
                    key
            );

            // 4. Mark successful in Redis
            idempotencyService.markCompleted(key);
            return ResponseEntity.ok("Transfer completed successfully.");

        } catch (Exception e) {
            // 5. If the database transaction fails, release the lock so they can retry
            idempotencyService.release(key);
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}