package com.platform.fleet.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record PricingResponse(
        UUID id,
        String rateType,
        BigDecimal amount,
        String currency
) {
}
