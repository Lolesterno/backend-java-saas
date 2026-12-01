package com.platform.admin.controller;

import com.platform.shared.error.NotFoundException;

import com.platform.admin.config.SecurityConfig;
import com.platform.admin.dto.AdminMetricsResponse;
import com.platform.admin.service.AdminService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminController.class)
@Import(SecurityConfig.class)
class AdminControllerTest {

    @Autowired MockMvc mockMvc;
    @MockBean AdminService adminService;

    @Test
    void metrics() throws Exception {
        when(adminService.getMetrics()).thenReturn(new AdminMetricsResponse(10, 8, 2, 3, 299.5, Map.of("pro", 4L)));

        mockMvc.perform(get("/admin/metrics").header("X-User-Type", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTenants").value(10))
                .andExpect(jsonPath("$.mrr").value(299.5))
                .andExpect(jsonPath("$.planDistribution.pro").value(4));
    }

    @Test
    void tenants() throws Exception {
        when(adminService.getAllTenants()).thenReturn(List.of(Map.of("id", "t1")));
        when(adminService.getTenantById("t1")).thenReturn(Map.of("id", "t1", "name", "Acme"));

        mockMvc.perform(get("/admin/tenants").header("X-User-Type", "ADMIN")).andExpect(jsonPath("$", hasSize(1)));
        mockMvc.perform(get("/admin/tenants/t1").header("X-User-Type", "ADMIN")).andExpect(jsonPath("$.name").value("Acme"));

        mockMvc.perform(patch("/admin/tenants/t1/status").header("X-User-Type", "ADMIN").param("active", "true"))
                .andExpect(status().isNoContent());
        verify(adminService).toggleTenantStatus("t1", true);
    }

    @Test
    void toggleStatus_missingParam_returns400() throws Exception {
        mockMvc.perform(patch("/admin/tenants/t1/status").header("X-User-Type", "ADMIN")).andExpect(status().isBadRequest());
    }

    @Test
    void plansAndSubscriptions() throws Exception {
        when(adminService.getAllPlans()).thenReturn(List.of(Map.of("name", "pro")));
        when(adminService.updatePlan(eq("p1"), any())).thenReturn(Map.of("id", "p1"));
        when(adminService.getAllSubscriptions()).thenReturn(List.of(Map.of(), Map.of()));

        mockMvc.perform(get("/admin/plans").header("X-User-Type", "ADMIN")).andExpect(jsonPath("$[0].name").value("pro"));
        mockMvc.perform(put("/admin/plans/p1").header("X-User-Type", "ADMIN").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"priceMonthly\":10,\"priceYearly\":100,\"maxMembers\":5,\"maxApiKeys\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("p1"));
        mockMvc.perform(get("/admin/subscriptions").header("X-User-Type", "ADMIN")).andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(post("/admin/subscriptions/t1/override").header("X-User-Type", "ADMIN").param("planName", "pro"))
                .andExpect(status().isNoContent());
        verify(adminService).overridePlan("t1", "pro");
    }

    @Test
    void withoutAdminHeader_isForbidden() throws Exception {
        mockMvc.perform(get("/admin/metrics")).andExpect(status().isForbidden());
        mockMvc.perform(patch("/admin/tenants/t1/status").param("active", "false")).andExpect(status().isForbidden());
        verifyNoInteractions(adminService);
    }

    @Test
    void tenantUserType_isForbidden() throws Exception {
        mockMvc.perform(get("/admin/tenants").header("X-User-Type", "USER")).andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/tenants").header("X-User-Type", "API_KEY")).andExpect(status().isForbidden());
        verifyNoInteractions(adminService);
    }

    // --- BUG-GEN-01: respuestas de error (ProblemDetail) ---

    @Test
    void unknownTenant_returns404() throws Exception {
        when(adminService.getTenantById("ghost")).thenThrow(new NotFoundException("Tenant not found: ghost"));

        mockMvc.perform(get("/admin/tenants/ghost").header("X-User-Type", "ADMIN"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Tenant not found: ghost"));
    }

    @Test
    void downstreamFailure_returns500WithoutInternals() throws Exception {
        when(adminService.getMetrics()).thenThrow(new RuntimeException("Connection refused: tenant-service:8082"));

        mockMvc.perform(get("/admin/metrics").header("X-User-Type", "ADMIN"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Internal server error"));
    }
}
