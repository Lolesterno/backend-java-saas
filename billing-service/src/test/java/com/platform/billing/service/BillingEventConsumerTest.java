package com.platform.billing.service;

import com.platform.billing.domain.Plan;
import com.platform.billing.domain.Subscription;
import com.platform.billing.repository.PlanRepository;
import com.platform.billing.repository.SubscriptionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BillingEventConsumerTest {

    @Mock StringRedisTemplate redisTemplate;
    @Mock BillingService billingService;
    @Mock PlanRepository planRepository;
    @Mock SubscriptionRepository subscriptionRepository;

    private BillingEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new BillingEventConsumer(redisTemplate, billingService, planRepository, subscriptionRepository);
    }

    private void process(Map<Object, Object> data) {
        MapRecord<String, Object, Object> record = StreamRecords.newRecord()
                .in("stream:tenant:created").withId(RecordId.of("1-0")).ofMap(data);
        ReflectionTestUtils.invokeMethod(consumer, "processMessage", record);
    }

    @Test
    void tenantCreated_createsActiveFreeSubscription() {
        UUID tenantId = UUID.randomUUID();
        Plan free = Plan.builder().id(UUID.randomUUID()).name("free").build();
        when(planRepository.findByNameAndActiveTrue("free")).thenReturn(Optional.of(free));

        process(Map.of("eventType", "TENANT_CREATED", "tenantId", tenantId.toString(), "ownerId", "x"));

        ArgumentCaptor<Subscription> captor = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).save(captor.capture());
        Subscription s = captor.getValue();
        assertThat(s.getTenantId()).isEqualTo(tenantId);
        assertThat(s.getPlan()).isSameAs(free);
        assertThat(s.getStatus()).isEqualTo("ACTIVE");
        assertThat(s.isCancelAtPeriodEnd()).isFalse();
        assertThat(s.getCurrentPeriodEnd()).isAfter(OffsetDateTime.now().plusYears(99));
    }

    @Test
    void missingFreePlan_isLoggedAndNothingSaved() {
        when(planRepository.findByNameAndActiveTrue("free")).thenReturn(Optional.empty());

        process(Map.of("eventType", "TENANT_CREATED", "tenantId", UUID.randomUUID().toString()));

        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void invalidTenantId_isSwallowed() {
        process(Map.of("eventType", "TENANT_CREATED", "tenantId", "not-a-uuid"));

        verifyNoInteractions(planRepository, subscriptionRepository);
    }

    @Test
    void otherEvents_areIgnored() {
        process(Map.of("eventType", "PLAN_ACTIVATED"));

        verifyNoInteractions(planRepository, subscriptionRepository);
    }

    @Test
    @DisplayName("BUG-TEN-04: init() arranca el consumidor en otro hilo y vuelve enseguida")
    void init_returnsImmediately() {
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(2), () -> consumer.init());
        } finally {
            consumer.stop();
        }
    }
}
