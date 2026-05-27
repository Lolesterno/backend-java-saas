package com.platform.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record PaymentIntentRequest(
        @NotNull BigDecimal amount,
        @NotBlank String currency,
        String description,
        String bookingId,
        String idempotencyKey
        ) {}
