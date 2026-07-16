package com.malak.ledger.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
public class IdempotencyService {

    private final StringRedisTemplate redisTemplate;
    // Prefix to organize our keys inside Redis
    private static final String KEY_PREFIX = "idempotency:";
    // Keep keys for 24 hours to prevent duplicate requests
    private static final Duration KEY_TTL = Duration.ofHours(24);

    public IdempotencyService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * Attempts to reserve an idempotency key in Redis.
     * @return true if the key is new and was successfully reserved, false if it already exists.
     */
    public boolean tryClaim(String key) {
        if (key == null || key.isBlank()) {
            return true; // If no key is provided, bypass checks (or throw an exception depending on requirements)
        }

        String redisKey = KEY_PREFIX + key;

        // SETNX (Set if Not Exists) with an expiration time
        Boolean success = redisTemplate.opsForValue().setIfAbsent(redisKey, "PENDING", KEY_TTL);
        return success != null && success;
    }

    /**
     * Updates the status in Redis (e.g., to "COMPLETED") once the transaction is safe.
     */
    public void markCompleted(String key) {
        if (key != null && !key.isBlank()) {
            redisTemplate.opsForValue().set(KEY_PREFIX + key, "COMPLETED", KEY_TTL);
        }
    }

    /**
     * Removes the key from Redis if the transaction fails, so the user can safely retry.
     */
    public void release(String key) {
        if (key != null && !key.isBlank()) {
            redisTemplate.delete(KEY_PREFIX + key);
        }
    }
}