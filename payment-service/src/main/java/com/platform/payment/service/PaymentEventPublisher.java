package com.platform.payment.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentEventPublisher {

    private final StringRedisTemplate redisTemplate;

    public void publishPaymentCompleted(String tenantId, String transactionId, String amount) {
        redisTemplate.opsForStream().add(
                "stream:payment:events",
                Map.of(
                        "eventType", "PAYMENT_COMPLETED",
                        "tenantId", tenantId,
                        "transactionId", transactionId,
                        "amount", amount
                )
        );
        log.info("Payment event published for tenant {}: transaction {}", tenantId, transactionId);
    }

    public void publishPaymentReversed(String tenantId, String transactionId) {
        redisTemplate.opsForStream().add(
                "stream:payment:events",
                Map.of(
                        "eventType", "PAYMENT_REVERSED",
                        "tenantId", tenantId,
                        "transactionId", transactionId
                )
        );
    }
}
