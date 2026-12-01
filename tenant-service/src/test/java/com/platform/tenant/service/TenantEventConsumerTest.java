package com.platform.tenant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import com.platform.shared.error.ConflictException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TenantEventConsumerTest {

    @Mock StringRedisTemplate redisTemplate;
    @Mock StreamOperations<String, Object, Object> streamOps;
    @Mock TenantService tenantService;

    private TenantEventConsumer consumer;

    private final String userId = UUID.randomUUID().toString();
    private final String tenantId = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {
        consumer = new TenantEventConsumer(redisTemplate, tenantService, new ObjectMapper());
        ReflectionTestUtils.setField(consumer, "streamKey", "stream:user:registered");
        ReflectionTestUtils.setField(consumer, "consumerGroup", "tenant-service");
        ReflectionTestUtils.setField(consumer, "consumerName", "tenant-1");
        when(redisTemplate.opsForStream()).thenReturn(streamOps);
    }

    @AfterEach
    void tearDown() {
        consumer.stop();
    }

    private MapRecord<String, Object, Object> userRegistered(String email) {
        return StreamRecords.newRecord()
                .in("stream:user:registered")
                .withId(RecordId.of("1-0"))
                .ofMap(Map.<Object, Object>of(
                        "eventType", "USER_REGISTERED",
                        "userId", userId,
                        "tenantId", tenantId,
                        "email", email));
    }

    private void process(MapRecord<String, Object, Object> record) {
        ReflectionTestUtils.invokeMethod(consumer, "processMessage", record);
    }

    @Test
    @DisplayName("USER_REGISTERED crea el tenant con el id del evento y el slug derivado del email")
    void userRegistered_createsTenantFromEmail() {
        process(userRegistered("john@acme.com"));

        verify(tenantService).createWithId(UUID.fromString(tenantId), "john", "john", userId);
    }

    @Test
    void slugCollision_retriesWithNumericSuffix() {
        when(tenantService.createWithId(any(), anyString(), eq("john"), anyString()))
                .thenThrow(new ConflictException("Slug already in use"));
        when(tenantService.createWithId(any(), anyString(), eq("john-1"), anyString()))
                .thenThrow(new ConflictException("Slug already in use"));

        process(userRegistered("John@acme.com"));

        verify(tenantService).createWithId(UUID.fromString(tenantId), "John", "john-2", userId);
    }

    @Test
    void otherEvents_areIgnored() {
        process(StreamRecords.newRecord().in("s").withId(RecordId.of("1-0"))
                .ofMap(Map.<Object, Object>of("eventType", "SOMETHING_ELSE")));

        verifyNoInteractions(tenantService);
    }

    @Test
    void unexpectedErrors_areSwallowed() {
        when(tenantService.createWithId(any(), anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("db down"));

        process(userRegistered("john@acme.com"));

        verify(tenantService, times(1)).createWithId(any(), anyString(), anyString(), anyString());
    }

    @Test
    void startConsuming_processesAndAcknowledgesMessages() {
        MapRecord<String, Object, Object> record = userRegistered("john@acme.com");
        when(streamOps.read(any(Consumer.class), any(StreamReadOptions.class), any(StreamOffset.class)))
                .thenReturn(List.of(record))
                .thenAnswer(inv -> {
                    Thread.currentThread().interrupt(); // corta el bucle tras la 1ª lectura
                    return null;
                });

        consumer.startConsuming();
        Thread.interrupted(); // limpia el flag para no afectar a otros tests

        verify(tenantService).createWithId(UUID.fromString(tenantId), "john", "john", userId);
        verify(streamOps).acknowledge("stream:user:registered", "tenant-service", record.getId());
    }

    @Test
    @DisplayName("BUG-TEN-01: el slug derivado del email se sanea")
    void slugIsSanitized() {
        process(userRegistered("john.doe+rent@acme.com"));

        verify(tenantService).createWithId(any(), anyString(), eq("john-doe-rent"), anyString());
    }

    @Test
    @DisplayName("BUG-TEN-02: un evento con datos inválidos no bloquea el consumidor")
    void invalidUserId_doesNotLoopForever() {
        MapRecord<String, Object, Object> bad = StreamRecords.newRecord().in("s").withId(RecordId.of("1-0"))
                .ofMap(Map.<Object, Object>of("eventType", "USER_REGISTERED", "userId", "not-a-uuid",
                        "tenantId", tenantId, "email", "john@acme.com"));
        when(tenantService.createWithId(any(), anyString(), anyString(), eq("not-a-uuid")))
                .thenThrow(new IllegalArgumentException("Invalid UUID string"));

        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> process(bad));
    }

    @Test
    @DisplayName("BUG-TEN-04: init() arranca el consumidor en otro hilo y vuelve enseguida")
    void init_returnsImmediately() {
        when(streamOps.read(any(Consumer.class), any(StreamReadOptions.class), any(StreamOffset.class)))
                .thenAnswer(inv -> { Thread.sleep(50); return null; });

        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> consumer.init());
    }

    @Test
    @DisplayName("BUG-TEN-02: un slug que siempre choca se abandona tras el máximo de intentos")
    void endlessSlugConflicts_giveUp() {
        when(tenantService.createWithId(any(), anyString(), anyString(), anyString()))
                .thenThrow(new ConflictException("Slug already in use"));

        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> process(userRegistered("john@acme.com")));

        verify(tenantService, times(TenantEventConsumer.MAX_SLUG_ATTEMPTS))
                .createWithId(any(), anyString(), anyString(), anyString());
    }

    @Test
    void toSlug_handlesEdgeCases() {
        org.assertj.core.api.Assertions.assertThat(TenantEventConsumer.toSlug("..Mr.X__")).isEqualTo("mr-x");
        org.assertj.core.api.Assertions.assertThat(TenantEventConsumer.toSlug("+++")).isEqualTo("tenant");
    }
}
