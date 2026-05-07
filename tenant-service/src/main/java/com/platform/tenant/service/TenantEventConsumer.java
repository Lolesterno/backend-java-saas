package com.platform.tenant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
@EnableAsync
@RequiredArgsConstructor
public class TenantEventConsumer {

    private final StringRedisTemplate redisTemplate;
    private final TenantService tenantService;
    private final ObjectMapper objectMapper;

    @Value("${redis.streams.user-registered-stream}")
    private String streamKey;

    @Value("${redis.streams.consumer-group}")
    private String consumerGroup;

    @Value("${redis.streams.consumer-name}")
    private String consumerName;

    @EventListener(ApplicationReadyEvent.class)
    public void init() {
        try {
            redisTemplate.opsForStream().createGroup(streamKey, ReadOffset.from("0"), consumerGroup);
            log.info("Consumer group '{}' created for stream '{}'", consumerGroup, streamKey);
        } catch (Exception e) {
            log.info("Costumer group '{}' already exists", consumerGroup);
        }
        startConsuming();
    }

    @Async
    public void startConsuming() {
        log.info("Starting Redis Stream consumer fot '{}'", streamKey);

        while (!Thread.currentThread().isInterrupted()) {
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
                log.error("Error consuming stream: {}", e.getMessage());
                sleep(3000);
            }
        }
    }

    private void processMessage(MapRecord<String, Object, Object> message) {
        try {
            Map<Object, Object> data = message.getValue();
            String eventType = (String) data.get("eventType");

            if ("USER_REGISTERED".equals(eventType)) {
               String userId = (String) data.get("userId");
               String tenantId = (String) data.get("tenantId");
               String email = (String) data.get("email");
               String tenantName = email.split("@")[0];
               String slug = tenantName.toLowerCase().replaceAll("[^a-z0-9]]", "-");

               String finalSlug = slug;
               int i = 1;
               while (true) {
                   try {
                       tenantService.createWithId(
                               UUID.fromString(tenantId),
                               tenantName,
                               finalSlug,
                               userId
                       );
                       log.info("Tenant created for user {} with id {} and slug '{}'", userId, tenantId, finalSlug);
                       break;
                   } catch (IllegalArgumentException ex) {
                       finalSlug = slug + "-" + i++;
                   }
               }
            }
        } catch (Exception e) {
            log.error("Error processing message {}: {}", message.getId(), e.getMessage());
        }
    }

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

}
