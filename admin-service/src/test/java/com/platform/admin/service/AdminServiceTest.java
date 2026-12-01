package com.platform.admin.service;

import com.platform.shared.error.NotFoundException;

import com.platform.admin.client.BillingClient;
import com.platform.admin.client.TenantClient;
import com.platform.admin.dto.AdminMetricsResponse;
import com.platform.admin.dto.PlanUpdateRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    @Mock TenantClient tenantClient;
    @Mock BillingClient billingClient;
    @InjectMocks AdminService adminService;

    private Map<String, Object> tenant(boolean active, String createdAt) {
        Map<String, Object> t = new HashMap<>();
        t.put("active", active);
        t.put("createdAt", createdAt);
        return t;
    }

    private Map<String, Object> subscription(String plan, Object price) {
        if (plan == null) return new HashMap<>();
        Map<String, Object> p = new HashMap<>();
        p.put("name", plan);
        p.put("priceMonthly", price);
        return Map.of("plan", p);
    }

    @Test
    void metrics_aggregateTenantsAndSubscriptions() {
        String now = OffsetDateTime.now(ZoneOffset.UTC).minusDays(1).toString();
        String old = OffsetDateTime.now(ZoneOffset.UTC).minusDays(30).toString();
        when(tenantClient.getAllTenants()).thenReturn(List.of(
                tenant(true, now), tenant(true, old), tenant(false, now),
                tenant(false, null), tenant(true, "fecha-invalida")));
        when(billingClient.getAllSubscriptions()).thenReturn(List.of(
                subscription("free", 0), subscription("pro", 29.99),
                subscription("pro", "29.99"), subscription(null, null), subscription("biz", "n/a")));

        AdminMetricsResponse m = adminService.getMetrics();

        assertThat(m.totalTenants()).isEqualTo(5);
        assertThat(m.activeTenants()).isEqualTo(3);
        assertThat(m.inactiveTenants()).isEqualTo(2);
        assertThat(m.newTenantsThisWeek()).isEqualTo(2);
        assertThat(m.mrr()).isEqualTo(59.98, org.assertj.core.data.Offset.offset(0.001));
        assertThat(m.planDistribution())
                .containsEntry("free", 1L).containsEntry("pro", 2L)
                .containsEntry("biz", 1L).containsEntry("unknow", 1L);
    }

    @Test
    void metrics_withNoData() {
        when(tenantClient.getAllTenants()).thenReturn(List.of());
        when(billingClient.getAllSubscriptions()).thenReturn(List.of());

        AdminMetricsResponse m = adminService.getMetrics();

        assertThat(m.totalTenants()).isZero();
        assertThat(m.mrr()).isZero();
        assertThat(m.planDistribution()).isEmpty();
    }

    @Test
    void getTenantById_notFound_throws() {
        when(tenantClient.getTenantById("x")).thenReturn(null);

        assertThatThrownBy(() -> adminService.getTenantById("x"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void getTenantById_found() {
        when(tenantClient.getTenantById("x")).thenReturn(Map.of("id", "x"));

        assertThat(adminService.getTenantById("x")).containsEntry("id", "x");
    }

    @Test
    void delegations() {
        adminService.toggleTenantStatus("t1", false);
        adminService.overridePlan("t1", "pro");
        adminService.getAllPlans();
        adminService.getAllSubscriptions();
        adminService.getAllTenants();

        verify(tenantClient).toggleTenantStatus("t1", false);
        verify(billingClient).overrideSubscriptionPlan("t1", "pro");
        verify(billingClient).getAllPlans();
        verify(billingClient).getAllSubscriptions();
        verify(tenantClient).getAllTenants();
    }

    @Test
    void updatePlan_fullRequest_isSentToBilling() {
        when(billingClient.updatePlan(eq("p1"), anyMap())).thenReturn(Map.of("id", "p1"));

        Map<String, Object> result = adminService.updatePlan("p1",
                new PlanUpdateRequest(new BigDecimal("10"), new BigDecimal("100"), 5, 3));

        assertThat(result).containsEntry("id", "p1");
        verify(billingClient).updatePlan("p1", Map.of(
                "priceMonthly", new BigDecimal("10"), "priceYearly", new BigDecimal("100"),
                "maxMembers", 5, "maxApiKeys", 3));
    }

    @Test
    void updatePlan_billingFailure_throws() {
        when(billingClient.updatePlan(any(), anyMap())).thenReturn(null);

        assertThatThrownBy(() -> adminService.updatePlan("p1",
                new PlanUpdateRequest(BigDecimal.ONE, BigDecimal.TEN, 1, 1)))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Failed to update plan");
    }

    @Test
    @DisplayName("BUG-ADM-03: una actualización parcial del plan solo envía los campos informados")
    void updatePlan_partialRequest_doesNotThrow() {
        when(billingClient.updatePlan(any(), anyMap())).thenReturn(Map.of("id", "p1"));

        assertThatCode(() -> adminService.updatePlan("p1", new PlanUpdateRequest(BigDecimal.ONE, null, null, null)))
                .doesNotThrowAnyException();
        verify(billingClient).updatePlan("p1", Map.of("priceMonthly", BigDecimal.ONE));
    }

    @Test
    void updatePlan_emptyRequest_isRejected() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> adminService.updatePlan("p1", new PlanUpdateRequest(null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(billingClient);
    }
}
