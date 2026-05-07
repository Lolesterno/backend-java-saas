package com.platform.billing.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record PlanResponse(
        UUID id,
        String name,
        String displayName,
        BigDecimal priceMonthly,
        BigDecimal priceYearly,
        Long maxRequests,
        Integer maxMembers,
        Integer maxApiKeys,
        List<String> features
) {
}
