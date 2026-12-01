package com.platform.billing.service;

import com.platform.billing.domain.Plan;
import com.platform.billing.domain.Subscription;
import com.platform.billing.repository.PlanRepository;
import com.platform.billing.repository.SubscriptionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class BillingEventConsumer {

    private final StringRedisTemplate redisTemplate;
    private final BillingService billingService;
    private final PlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;

    @Value("${redis.streams.tenant-created-stream}")
    private String streamKey;

    @Value("${redis.streams.consumer-group}")
    private String consumerGroup;

    @Value("${redis.streams.consumer-name}")
    private String consumerName;

    private volatile Thread consumerThread;
    private volatile boolean running = true;

    @EventListener(ApplicationReadyEvent.class)
    public void init() {
        try {
            redisTemplate.opsForStream().createGroup(streamKey, ReadOffset.from("0"), consumerGroup);
            log.info("Consumer group '{}' created for stream '{}'", consumerGroup, streamKey);
        } catch (Exception e) {
            log.info("Consumer group '{}' already exists", consumerGroup);
        }
        // Hilo propio: la auto-invocación de un método @Async no pasa por el proxy y
        // el bucle bloqueaba el hilo que publica ApplicationReadyEvent (BUG-TEN-04).
        consumerThread = Thread.ofPlatform()
                .name("billing-stream-consumer")
                .daemon(true)
                .start(this::startConsuming);
    }

    @PreDestroy
    public void stop() {
        running = false;
        Thread t = consumerThread;
        if (t != null) {
            t.interrupt();
        }
    }

    public void startConsuming() {
        log.info("Starting Redis Stream consumer for '{}'", streamKey);
        while (running && !Thread.currentThread().isInterrupted()) {
            try {
                List<MapRecord<String, Object, Object>> messages = redisTemplate.opsForStream()
                        .read(Consumer.from(consumerGroup, consumerName),
                                StreamReadOptions.empty().count(10).block(Duration.ofSeconds(2)),
                                StreamOffset.create(streamKey, ReadOffset.lastConsumed()));
                if (messages != null) {
                    for (MapRecord<String, Object, Object> message : messages) {
                        processMessage(message);
                        redisTemplate.opsForStream().acknowledge(streamKey, consumerGroup, message.getId());
                    }
                }
            } catch (Exception e) {
                if (!running) {
                    break;
                }
                log.error("Error consuming billing stream: {}", e.getMessage());
                sleep(3000);
            }
        }
    }

    private void processMessage(MapRecord<String, Object, Object> message) {
        try {
            Map<Object, Object> data = message.getValue();
            String eventType = (String) data.get("eventType");

            if ("TENANT_CREATED".equals(eventType)) {
                UUID tenantId = UUID.fromString((String) data.get("tenantId"));

                Plan freePlan = planRepository.findByNameAndActiveTrue("free")
                        .orElseThrow(() -> new RuntimeException("Free plan not found"));

                Subscription subscription = Subscription.builder()
                        .tenantId(tenantId)
                        .plan(freePlan)
                        .status("ACTIVE")
                        .currentPeriodStart(OffsetDateTime.now())
                        .currentPeriodEnd(OffsetDateTime.now().plusYears(100))
                        .cancelAtPeriodEnd(false)
                        .build();

                subscriptionRepository.save(subscription);
                log.info("Free subscription created for tenant {}", tenantId);
            }
        } catch (Exception e) {
            log.error("Error processing billing message {}: {}", message.getId(), e.getMessage());
        }
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

}
