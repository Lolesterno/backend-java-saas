package com.platform.fleet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record PricingRequest(
        @NotBlank String rateType,
        @NotNull BigDecimal amount,
        String currency
        ) {
}
