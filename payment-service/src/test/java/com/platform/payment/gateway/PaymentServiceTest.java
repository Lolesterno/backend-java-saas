package com.platform.payment.gateway;

import com.platform.shared.error.ConflictException;

import com.platform.payment.config.TenantContext;
import com.platform.payment.dto.ChargeResponse;
import com.platform.payment.dto.PaymentIntentRequest;
import com.platform.payment.dto.PaymentIntentResponse;
import com.platform.payment.dto.TransactionResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PaymentServiceTest {

    @Mock GatewayFactory gatewayFactory;
    @Mock PaymentGateway gateway;
    @Mock StringRedisTemplate redisTemplate;
    @Mock ValueOperations<String, String> valueOps;
    @Mock StreamOperations<String, Object, Object> streamOps;
    @Mock JdbcTemplate jdbcTemplate;

    private PaymentService paymentService;
    private final String tenantId = "123e4567-e89b-12d3-a456-426614174000";
    private final String schema = "tenant_123e4567_e89b_12d3_a456_426614174000";

    @BeforeEach
    void setUp() {
        paymentService = new PaymentService(gatewayFactory, redisTemplate, jdbcTemplate);
        TenantContext.setTenantId(tenantId);
        when(gatewayFactory.getGateway()).thenReturn(gateway);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(redisTemplate.opsForStream()).thenReturn(streamOps);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    /** Devuelve los argumentos (sql, args...) de las llamadas a jdbcTemplate.update. */
    private List<Object[]> jdbcUpdates() {
        return mockingDetails(jdbcTemplate).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("update"))
                .map(Invocation::getArguments)
                .toList();
    }

    private ChargeResponse charge(String status) {
        return new ChargeResponse(UUID.randomUUID(), status, new BigDecimal("29.99"), "USD", "4242", "VISA",
                "succeeded", "succeeded", "pi_1", OffsetDateTime.now());
    }

    @Test
    void createPaymentIntent_recordsPendingTransactionInTenantSchema() {
        PaymentIntentRequest request = new PaymentIntentRequest(new BigDecimal("150.00"), "COP", "Reserva", "b-1", null);
        when(gateway.createPaymentIntent(request))
                .thenReturn(new PaymentIntentResponse("pi_1", "secret", "requires_payment_method", 15000L, "cop"));

        PaymentIntentResponse response = paymentService.createPaymentIntent(request);

        assertThat(response.paymentIntentId()).isEqualTo("pi_1");
        List<Object[]> updates = jdbcUpdates();
        assertThat(updates).hasSize(1);
        Object[] args = updates.get(0);
        assertThat((String) args[0]).startsWith("INSERT INTO " + schema + ".transactions");
        assertThat(args[2]).isEqualTo(UUID.fromString(tenantId));
        assertThat(args[3]).isEqualTo(new BigDecimal("150.00"));
        assertThat(args[5]).isEqualTo("PENDING");
        assertThat(args[6]).isEqualTo("pi_1");
        verifyNoInteractions(valueOps);
    }

    @Test
    void createPaymentIntent_withIdempotencyKey_registersItFor24h() {
        PaymentIntentRequest request = new PaymentIntentRequest(BigDecimal.TEN, "USD", null, null, "idem-1");
        when(valueOps.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        when(gateway.createPaymentIntent(request)).thenReturn(new PaymentIntentResponse("pi_1", "s", "x", 1000L, "usd"));

        paymentService.createPaymentIntent(request);

        verify(valueOps).setIfAbsent("idempotency:pi:" + tenantId + ":idem-1", "IN_PROGRESS", 24, TimeUnit.HOURS);
    }

    @Test
    @DisplayName("BUG-PAY-02 corregido: una clave repetida devuelve el mismo intent sin crear otro cobro")
    void duplicatedIdempotencyKey_doesNotCreateSecondIntent() {
        PaymentIntentRequest request = new PaymentIntentRequest(BigDecimal.TEN, "USD", null, null, "idem-1");
        when(valueOps.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(false);
        when(valueOps.get("idempotency:pi:" + tenantId + ":idem-1")).thenReturn(
                "{\"paymentIntentId\":\"pi_1\",\"clientSecret\":\"secret\",\"status\":\"requires_payment_method\",\"amount\":1000,\"currency\":\"usd\"}");

        PaymentIntentResponse response = paymentService.createPaymentIntent(request);

        assertThat(response).isEqualTo(new PaymentIntentResponse("pi_1", "secret", "requires_payment_method", 1000L, "usd"));
        verify(gateway, never()).createPaymentIntent(any());
        assertThat(jdbcUpdates()).isEmpty();
    }

    @Test
    void duplicatedIdempotencyKey_whileFirstIsInProgress_isRejected() {
        PaymentIntentRequest request = new PaymentIntentRequest(BigDecimal.TEN, "USD", null, null, "idem-1");
        when(valueOps.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(false);
        when(valueOps.get(anyString())).thenReturn("IN_PROGRESS");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> paymentService.createPaymentIntent(request))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already being processed");
        verify(gateway, never()).createPaymentIntent(any());
    }

    @Test
    void idempotentRequest_storesResponseForRetries() {
        PaymentIntentRequest request = new PaymentIntentRequest(BigDecimal.TEN, "USD", null, null, "idem-1");
        when(valueOps.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        when(gateway.createPaymentIntent(request)).thenReturn(new PaymentIntentResponse("pi_1", "s", "x", 1000L, "usd"));

        paymentService.createPaymentIntent(request);

        verify(valueOps).set(eq("idempotency:pi:" + tenantId + ":idem-1"), contains("\"paymentIntentId\":\"pi_1\""),
                eq(24L), eq(TimeUnit.HOURS));
    }

    @Test
    void failedCreation_releasesIdempotencyKey() {
        PaymentIntentRequest request = new PaymentIntentRequest(BigDecimal.TEN, "USD", null, null, "idem-1");
        when(valueOps.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        when(gateway.createPaymentIntent(request)).thenThrow(new RuntimeException("stripe down"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> paymentService.createPaymentIntent(request))
                .hasMessageContaining("stripe down");
        verify(redisTemplate).delete("idempotency:pi:" + tenantId + ":idem-1");
    }

    @Test
    void confirmPayment_approved_updatesTransactionAndPublishesEvent() {
        UUID internalId = UUID.randomUUID();
        when(gateway.confirmPayment("pi_1")).thenReturn(charge("APPROVED"));
        when(jdbcTemplate.queryForObject(anyString(), eq(UUID.class), eq("pi_1"))).thenReturn(internalId);

        ChargeResponse response = paymentService.confirmPayment("pi_1");

        assertThat(response.transactionId()).isEqualTo(internalId);
        assertThat(response.status()).isEqualTo("APPROVED");
        Object[] update = jdbcUpdates().get(0);
        assertThat((String) update[0]).startsWith("UPDATE " + schema + ".transactions SET status");
        assertThat(update[1]).isEqualTo("APPROVED");
        assertThat(update[2]).isEqualTo("4242");
        assertThat(update[3]).isEqualTo("VISA");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> event = ArgumentCaptor.forClass(Map.class);
        verify(streamOps).add(eq("stream:payment:events"), event.capture());
        assertThat(event.getValue())
                .containsEntry("eventType", "PAYMENT_COMPLETED")
                .containsEntry("tenantId", tenantId)
                .containsEntry("paymentIntentId", "pi_1")
                .containsEntry("amount", "29.99");
    }

    @Test
    void confirmPayment_declined_doesNotPublishEvent() {
        when(gateway.confirmPayment("pi_1")).thenReturn(charge("DECLINED"));

        ChargeResponse response = paymentService.confirmPayment("pi_1");

        assertThat(response.status()).isEqualTo("DECLINED");
        verifyNoInteractions(streamOps);
    }

    @Test
    void confirmPayment_eventFailure_isTolerated() {
        when(gateway.confirmPayment("pi_1")).thenReturn(charge("APPROVED"));
        when(streamOps.add(anyString(), any(Map.class))).thenThrow(new RuntimeException("redis down"));

        assertThat(paymentService.confirmPayment("pi_1").status()).isEqualTo("APPROVED");
    }

    @Test
    void refund_marksTransactionReversed() {
        when(gateway.refund("pi_1", "fraudulent")).thenReturn(charge("REVERSED"));

        ChargeResponse response = paymentService.refund("pi_1", "fraudulent");

        assertThat(response.status()).isEqualTo("REVERSED");
        Object[] update = jdbcUpdates().get(0);
        assertThat((String) update[0]).contains(schema + ".transactions SET status = 'REVERSED'");
        assertThat(update[2]).isEqualTo("pi_1");
    }

    @Test
    @SuppressWarnings("unchecked")
    void listTransactions_queriesTenantSchemaAndMapsRows() throws Exception {
        ArgumentCaptor<RowMapper<TransactionResponse>> mapper = ArgumentCaptor.forClass(RowMapper.class);
        when(jdbcTemplate.query(contains(schema + ".transactions"), mapper.capture())).thenReturn(List.of());

        paymentService.listTransactions();

        UUID id = UUID.randomUUID();
        OffsetDateTime created = OffsetDateTime.now();
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("id")).thenReturn(id.toString());
        when(rs.getBigDecimal("amount")).thenReturn(new BigDecimal("10.00"));
        when(rs.getString("currency")).thenReturn("COP");
        when(rs.getString("status")).thenReturn("APPROVED");
        when(rs.getString("card_last_four")).thenReturn("4242");
        when(rs.getObject("created_at", OffsetDateTime.class)).thenReturn(created);

        TransactionResponse row = mapper.getValue().mapRow(rs, 0);

        assertThat(row.id()).isEqualTo(id);
        assertThat(row.amount()).isEqualByComparingTo("10.00");
        assertThat(row.status()).isEqualTo("APPROVED");
        assertThat(row.cardLastFour()).isEqualTo("4242");
        assertThat(row.createdAt()).isEqualTo(created);
    }
}
