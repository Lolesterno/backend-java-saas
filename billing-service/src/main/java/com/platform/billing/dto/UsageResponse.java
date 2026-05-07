package com.platform.billing.dto;

import java.util.UUID;

public record UsageResponse(
        UUID tenantId,
        String period,
        Long requestsUsed,
        Long requestsLimit,
        double usagePercent
) {
}
