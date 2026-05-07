package com.platform.payment.dto;

public record TokenizeResponse(
        String token,
        String lastFour,
        String brand,
        String expiryMonth,
        String expiryYear,
        String cardHolder
) {}
