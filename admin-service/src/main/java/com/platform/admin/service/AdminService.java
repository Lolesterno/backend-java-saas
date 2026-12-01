package com.platform.admin.service;

import com.platform.shared.error.NotFoundException;

import com.platform.admin.client.BillingClient;
import com.platform.admin.client.TenantClient;
import com.platform.admin.dto.AdminMetricsResponse;
import com.platform.admin.dto.PlanUpdateRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminService {

    private final TenantClient tenantClient;
    private final BillingClient billingClient;

    public AdminMetricsResponse getMetrics() {
        List<Map<String, Object>> tenants = tenantClient.getAllTenants();
        List<Map<String, Object>> subscriptions = billingClient.getAllSubscriptions();

        long total = tenants.size();
        long active = tenants.stream()
                .filter(t -> Boolean.TRUE.equals(t.get("active")))
                .count();

        long inactive = total - active;

        OffsetDateTime weekAgo = OffsetDateTime.now(ZoneOffset.UTC).minusDays(7);
        long newThisWeek = tenants.stream()
                .filter(t -> {
                    try {
                        String createdAt = (String) t.get("createdAt");
                        if (createdAt == null) return false;
                        return OffsetDateTime.parse(createdAt).isAfter(weekAgo);
                    } catch (Exception e) {
                        return false;
                    }
                })
                .count();

        Map<String, Long> planDist = subscriptions.stream()
                .collect(Collectors.groupingBy(
                        s -> {
                            try {
                                Map<?, ?> plan = (Map<?, ?>) s.get("plan");
                                return plan != null ? (String) plan.get("name") : "unknow";
                            } catch (Exception e) {
                                return "unknow";
                            }
                        },
                        Collectors.counting()
                ));

        double mrr = subscriptions.stream()
                .mapToDouble(s -> {
                    try {
                        Map<?, ?> plan = (Map<?, ?>) s.get("plan");
                        if (plan == null) return 0.0;
                        Object price = plan.get("priceMonthly");
                        if (price instanceof Number) return ((Number) price).doubleValue();
                        return Double.parseDouble(price.toString());
                    } catch (Exception e) {
                        return 0.0;
                    }
                })
                .sum();

        return new AdminMetricsResponse(total, active, inactive, newThisWeek, mrr, planDist);

    }

    public List<Map<String, Object>> getAllTenants() {
        return tenantClient.getAllTenants();
    }

    public Map<String, Object> getTenantById(String id) {
        Map<String, Object> tenant = tenantClient.getTenantById(id);
        if (tenant == null) throw new NotFoundException("Tenant not found: " + id);
        return tenant;
    }

    public void toggleTenantStatus(String id, boolean active) {
        tenantClient.toggleTenantStatus(id, active);
    }
    public List<Map<String, Object>> getAllPlans() {
        return billingClient.getAllPlans();
    }

    public Map<String, Object> updatePlan(String planId, PlanUpdateRequest request) {
        // BUG-ADM-03: Map.of no admite null; solo se envían los campos informados
        Map<String, Object> updates = new java.util.LinkedHashMap<>();
        if (request.priceMonthly() != null) updates.put("priceMonthly", request.priceMonthly());
        if (request.priceYearly() != null) updates.put("priceYearly", request.priceYearly());
        if (request.maxMembers() != null) updates.put("maxMembers", request.maxMembers());
        if (request.maxApiKeys() != null) updates.put("maxApiKeys", request.maxApiKeys());
        if (updates.isEmpty()) {
            throw new IllegalArgumentException("At least one field must be provided");
        }
        Map<String, Object> result = billingClient.updatePlan(planId, updates);
        if (result == null) throw new RuntimeException("Failed to update plan");
        return result;
    }

    public List<Map<String, Object>> getAllSubscriptions() {
        return billingClient.getAllSubscriptions();
    }

    public void overridePlan(String tenantId, String planName) {
        billingClient.overrideSubscriptionPlan(tenantId, planName);
        log.info("Admin override plan for tenant {}: {}", tenantId, planName);
    }
}
