package com.platform.payment.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class FraudEngine {

    private final StringRedisTemplate redisTemplate;

    public FraudEngine(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public record FraudResult(boolean blocked, int score, String reason) {}

    public FraudResult evaluate(String tenantId, String cardToken, BigDecimal amount) {
        int score = 0;
        String reason = null;

        if (amount.compareTo(new BigDecimal("100000000")) > 0) {
            score += 40;
            reason = "HIGH_AMOUNT";
            log.warn("Fraud rule HIGH_AMOUNT triggered for tenant {}", tenantId);
        }

        String velocityKey = "fraud:velocity:" + tenantId + ":" + cardToken;
        Long count = redisTemplate.opsForValue().increment(velocityKey);

        if (count != null && count == 1) {
            redisTemplate.expire(velocityKey, 60, TimeUnit.SECONDS);
        }
        if (count != null && count > 5) {
            score += 60;
            reason = "VELOCITY_EXCEEDED";
            log.warn("Fraud rule VELOCITY_EXCEEDED triggered for tenant {}: {} attempts", tenantId, count);
        }

        if (amount.compareTo(new BigDecimal("9999")) == 0 || amount.compareTo(new BigDecimal("999")) == 0) {
            score += 20;
            if (reason == null) reason = "SUSPICIOUS_AMOUNT";
        }

        boolean blocked = score >= 60;
        return new FraudResult(blocked, score, reason != null ? reason : "APPROVED");
    }
}
