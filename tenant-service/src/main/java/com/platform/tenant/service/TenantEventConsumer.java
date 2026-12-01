package com.platform.tenant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import com.platform.shared.error.ConflictException;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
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

    /** Intentos máximos de slug con sufijo numérico antes de descartar el evento. */
    static final int MAX_SLUG_ATTEMPTS = 50;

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
                .name("tenant-stream-consumer")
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
        log.info("Starting Redis Stream consumer fot '{}'", streamKey);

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
               String slug = toSlug(tenantName);

               UUID tenantUuid = UUID.fromString(tenantId);
               UUID.fromString(userId); // datos inválidos: se descarta el evento en vez de reintentar (BUG-TEN-02)

               // Solo un slug ocupado (ConflictException) provoca reintento con sufijo,
               // y con un límite: cualquier otro error descarta el evento (BUG-TEN-02).
               String finalSlug = slug;
               for (int attempt = 1; ; attempt++) {
                   try {
                       tenantService.createWithId(tenantUuid, tenantName, finalSlug, userId);
                       log.info("Tenant created for user {} with id {} and slug '{}'", userId, tenantId, finalSlug);
                       break;
                   } catch (ConflictException ex) {
                       if (attempt >= MAX_SLUG_ATTEMPTS) {
                           throw ex;
                       }
                       finalSlug = slug + "-" + attempt;
                   }
               }
            }
        } catch (Exception e) {
            log.error("Error processing message {}: {}", message.getId(), e.getMessage());
        }
    }

    /** Slug válido para ^[a-z0-9-]+$ (BUG-TEN-01). */
    static String toSlug(String value) {
        String slug = value.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        return slug.isEmpty() ? "tenant" : slug;
    }

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

}
