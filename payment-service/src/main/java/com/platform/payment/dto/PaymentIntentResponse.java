package com.platform.payment.dto;

public record PaymentIntentResponse(
        String paymentIntentId,
        String clientSecret,
        String status,
        Long amount,
        String currency
) {
}
