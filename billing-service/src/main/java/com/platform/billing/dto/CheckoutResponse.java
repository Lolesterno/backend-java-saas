package com.platform.billing.dto;

public record CheckoutResponse(
        String clientSecret,
        String paymentIntentId,
        String planName,
        Long amount,
        String currency,
        String publicKey
) {
}
