package com.platform.payment.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record TransactionResponse(
        UUID id,
        BigDecimal amount,
        String currency,
        String status,
        String cardLastFour,
        String cardBrand,
        String responseCode,
        String responseMessage,
        String description,
        OffsetDateTime createdAt
) {
}
