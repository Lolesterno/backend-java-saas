package com.platform.admin.dto;

import java.util.Map;

public record AdminMetricsResponse(
        long totalTenants,
        long activeTenants,
        long inactiveTenants,
        long newTenantsThisWeek,
        double mrr,
        Map<String, Long> planDistribution
) {
}
