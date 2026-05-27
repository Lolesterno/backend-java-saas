package com.platform.payment.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record ChargeResponse(
        UUID transactionId,
        String status,
        BigDecimal amount,
        String currency,
        String cardLastFour,
        String cardBrand,
        String responseCode,
        String responseMessage,
        String gatewayTransactionId,
        OffsetDateTime createdAt
) {
}
