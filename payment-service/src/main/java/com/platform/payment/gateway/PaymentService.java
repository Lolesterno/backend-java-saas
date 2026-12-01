package com.platform.payment.gateway;

import com.platform.shared.error.ConflictException;

import com.platform.payment.config.TenantContext;
import com.platform.payment.dto.ChargeResponse;
import com.platform.payment.dto.PaymentIntentRequest;
import com.platform.payment.dto.PaymentIntentResponse;
import com.platform.payment.dto.TransactionResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final GatewayFactory gatewayFactory;
    private final StringRedisTemplate redisTemplate;
    private final JdbcTemplate jdbcTemplate;

    private static final String IN_PROGRESS = "IN_PROGRESS";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    // Payment Intent

    public PaymentIntentResponse createPaymentIntent(PaymentIntentRequest request) {
        String tenantId = TenantContext.getTenantId();
        String schema = TenantContext.getSchema();

        String idempotencyKey = request.idempotencyKey() != null
                ? "idempotency:pi:" + tenantId + ":" + request.idempotencyKey()
                : null;

        if (idempotencyKey != null) {
            Boolean isNew = redisTemplate.opsForValue().setIfAbsent(idempotencyKey, IN_PROGRESS, 24, TimeUnit.HOURS);
            if (Boolean.FALSE.equals(isNew)) {
                // Reintento o doble clic: se devuelve el mismo PaymentIntent, nunca uno nuevo (BUG-PAY-02)
                log.info("Duplicate PaymentIntent request: {}", request.idempotencyKey());
                return previousResponse(idempotencyKey);
            }
        }

        PaymentIntentResponse response;
        try {
            PaymentGateway gateway = gatewayFactory.getGateway();
            response = gateway.createPaymentIntent(request);

            jdbcTemplate.update(
                    "INSERT INTO " + schema + ".transactions " +
                            "(id, tenant_id, amount, currency, status, response_code, " +
                            "response_message, idempotency_key, description, created_at, updated_at) " +
                            "VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(), UUID.fromString(tenantId),
                    request.amount(), request.currency(),
                    "PENDING", response.paymentIntentId(),
                    "PaymentIntent created", request.idempotencyKey(),
                    request.description(), OffsetDateTime.now(), OffsetDateTime.now()
            );
        } catch (RuntimeException e) {
            // Si falla, se libera la clave para que el cliente pueda reintentar
            if (idempotencyKey != null) redisTemplate.delete(idempotencyKey);
            throw e;
        }

        if (idempotencyKey != null) {
            try {
                redisTemplate.opsForValue().set(idempotencyKey, MAPPER.writeValueAsString(response), 24, TimeUnit.HOURS);
            } catch (JsonProcessingException e) {
                log.error("Could not store idempotent response: {}", e.getMessage());
            }
        }

        log.info("PaymentIntent created for tenant {}: {}", tenantId, response.paymentIntentId());
        return response;
    }

    private PaymentIntentResponse previousResponse(String idempotencyKey) {
        String stored = redisTemplate.opsForValue().get(idempotencyKey);
        if (stored == null || IN_PROGRESS.equals(stored)) {
            throw new ConflictException("A payment with this idempotency key is already being processed");
        }
        try {
            return MAPPER.readValue(stored, PaymentIntentResponse.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupted idempotency record", e);
        }
    }

    // Confirmacion del pago

    public ChargeResponse confirmPayment(String paymentIntentId) {
        String tenantId = TenantContext.getTenantId();
        String schema = TenantContext.getSchema();

        PaymentGateway gateway = gatewayFactory.getGateway();
        ChargeResponse response = gateway.confirmPayment(paymentIntentId);

        // Busqueda del UUID interno de la transaccion
        UUID internalTxId = jdbcTemplate.queryForObject(
                "SELECT id FROM " + schema + ".transactions WHERE response_code = ?",
                UUID.class, paymentIntentId
        );

        // Actualizacion de la transaccion en DB
        jdbcTemplate.update(
                "UPDATE " + schema + ".transactions SET status = ?, " +
                        "card_last_four = ?, card_brand = ?, updated_at = ? " +
                        "WHERE response_code = ?",
                response.status(), response.cardLastFour(),
                response.cardBrand(), OffsetDateTime.now(), paymentIntentId
        );

        if ("APPROVED".equals(response.status())) {
            publishPaymentEvent(tenantId, response, paymentIntentId);
        }

        return new ChargeResponse(
                internalTxId != null ? internalTxId : response.transactionId(),
                response.status(),
                response.amount(),
                response.currency(),
                response.cardLastFour(),
                response.cardBrand(),
                response.responseCode(),
                response.responseMessage(),
                response.gatewayTransactionId(),
                response.createdAt()
        );
    }

    // Reversar pago

    public ChargeResponse refund(String paymentIntentId, String reason) {
        String tenantId = TenantContext.getTenantId();
        String schema = TenantContext.getSchema();

        PaymentGateway gateway = gatewayFactory.getGateway();
        ChargeResponse response = gateway.refund(paymentIntentId, reason);

        jdbcTemplate.update(
                "UPDATE " + schema + ".transactions SET status = 'REVERSED', " +
                        "updated_at = ? WHERE response_code = ?",
                OffsetDateTime.now(), paymentIntentId
        );

        return response;
    }

    // Historial

    public List<TransactionResponse> listTransactions() {
        String schema = TenantContext.getSchema();
        return jdbcTemplate.query(
                "SELECT id, amount, currency, status, card_last_four, card_brand, " +
                        "response_code, response_message, description, created_at " +
                        "FROM " + schema + ".transactions ORDER BY created_at DESC LIMIT 50",
                (rs, row) -> new TransactionResponse(
                        UUID.fromString(rs.getString("id")),
                        rs.getBigDecimal("amount"),
                        rs.getString("currency"),
                        rs.getString("status"),
                        rs.getString("card_last_four"),
                        rs.getString("card_brand"),
                        rs.getString("response_code"),
                        rs.getString("response_message"),
                        rs.getString("description"),
                        rs.getObject("created_at", OffsetDateTime.class)
                )
        );
    }

    // Redis Events

    private void publishPaymentEvent(String tenantId, ChargeResponse response, String paymentIntentId) {
        try {
            redisTemplate.opsForStream().add(
             "stream:payment:events",
             Map.of(
                     "eventType", "PAYMENT_COMPLETED",
                     "tenantId", tenantId,
                     "paymentIntentId", paymentIntentId,
                     "amount", response.amount().toString(),
                     "status", response.status()
                )
            );
        } catch (Exception e) {
            log.error("Failed to publish payment event: {}", e.getMessage());
        }
    }
}
