package com.platform.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record UpdatePaymentRequest(
        @NotNull UUID transactionId,
        @NotBlank String paymentStatus
        ) {}
