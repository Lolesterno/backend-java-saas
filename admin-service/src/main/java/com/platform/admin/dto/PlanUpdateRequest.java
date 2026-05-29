package com.platform.admin.dto;

import java.math.BigDecimal;

public record PlanUpdateRequest(
        BigDecimal priceMonthly,
        BigDecimal priceYearly,
        Integer maxMembers,
        Integer maxApiKeys
) {
}
