package com.platform.payment.service;

import com.platform.payment.config.TenantContext;
import com.platform.payment.domain.CardVault;
import com.platform.payment.dto.ChargeRequest;
import com.platform.payment.dto.ChargeResponse;
import com.platform.payment.repository.CardVaultRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentProcessor {

    private final CardVaultRepository cardVaultRepository;
    private final FraudEngine fraudEngine;
    private final PaymentEventPublisher eventPublisher;
    private final StringRedisTemplate redisTemplate;
    private final JdbcTemplate jdbcTemplate;

    private static final java.util.Map<String, String[]> CARD_RESPONSES = java.util.Map.of(
            "1111", new String[]{"00", "APPROVED"},
            "0002", new String[]{"51", "INSUFFICIENT_FUNDS"},
            "0069", new String[]{"54", "EXPIRED_CARD"},
            "0119", new String[]{"96", "SYSTEM_ERROR"},
            "9995", new String[]{"59", "FRAUD_SUSPECTED"}
    );

    public ChargeResponse charge(ChargeRequest request) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        String schema = TenantContext.getSchema();

        if (request.idempotencyKey() != null) {
            String idempKey = "idempotency:" + tenantId + ":" + request.idempotencyKey();
            Boolean exists = redisTemplate.opsForValue().setIfAbsent(idempKey, "1", 24, TimeUnit.HOURS);

            if (Boolean.FALSE.equals(exists)) {
                log.info("Duplicate request detected for key: {}", request.idempotencyKey());
                return getExistingTransaction(schema, request.idempotencyKey());
            }
        }

        CardVault card = cardVaultRepository.findByTokenAndActiveTrue(request.cardToken())
                .orElseThrow(() -> new IllegalArgumentException("Card token not found or inactive"));

        FraudEngine.FraudResult fraud = fraudEngine.evaluate(
                tenantId.toString(), request.cardToken(), request.amount()
        );

        if (fraud.blocked()) {
            return saveAndReturn(schema, tenantId, request, card, "DECLINED", "59", "FRAUD_SUSPECTED");
        }

        // Simulacion de respuesta de un banco segun sus ultimos 4 digitos
        String[] bankResponse = CARD_RESPONSES.getOrDefault(card.getLastFour(), new String[]{"00", "APPROVED"});

        String status = "00".equals(bankResponse[0]) ? "APPROVED" : "DECLINED";

        ChargeResponse response = saveAndReturn(schema, tenantId, request, card, status, bankResponse[0], bankResponse[1]);

        if("APPROVED".equals(status)) {
            eventPublisher.publishPaymentCompleted(tenantId.toString(), response.transactionId().toString(), request.amount().toString());
        }

        return response;
    }

    private ChargeResponse saveAndReturn(String schema, UUID tenantId, ChargeRequest request, CardVault card, String status, String code, String message) {
        UUID txId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        jdbcTemplate.update( "INSERT INTO " + schema + ".transactions " +
                        "(id, tenant_id, amount, currency, status, card_token, card_last_four, card_brand, " +
                        "response_code, response_message, idempotency_key, description, created_at, updated_at) " +
                        "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                txId, tenantId, request.amount(), request.currency(),
                status, request.cardToken(), card.getLastFour(), card.getBrand(),
                code, message, request.idempotencyKey(), request.description(), now, now);

        log.info("Transaction {} - Status: {} - Amount: {} - Card: ****{}",
                txId, status, request.amount(), card.getLastFour());

        return new ChargeResponse(txId, status, request.amount(), request.currency(), card.getLastFour(), card.getBrand(), code, message, now);
    }

    private ChargeResponse getExistingTransaction(String schema, String idempotencyKey) {
        return jdbcTemplate.queryForObject(
                "SELECT id, status, amount, currency, card_last_four, card_brand, " +
                        "response_code, response_message, created_at FROM " + schema +
                        ".transactions WHERE idempotency_key = ?",
                (rs, row) -> new ChargeResponse(
                        UUID.fromString(rs.getString("id")),
                        rs.getString("status"),
                        rs.getBigDecimal("amount"),
                        rs.getString("currency"),
                        rs.getString("card_last_four"),
                        rs.getString("card_brand"),
                        rs.getString("response_code"),
                        rs.getString("response_message"),
                        rs.getObject("created_at", OffsetDateTime.class)
                ), idempotencyKey
        );
    }

}
