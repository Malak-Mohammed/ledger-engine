package com.malak.ledger.security;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class IdempotencyGuard {

    private final StringRedisTemplate redisTemplate;

    public IdempotencyGuard(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public boolean acquireLock(String key, Duration ttl) {
        String redisKey = "idempotency:" + key;
        Boolean isFirstRequest = redisTemplate.opsForValue()
                .setIfAbsent(redisKey, "IN_PROGRESS", ttl);

        return Boolean.TRUE.equals(isFirstRequest);
    }
}