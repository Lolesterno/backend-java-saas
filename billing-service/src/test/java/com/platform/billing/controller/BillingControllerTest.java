package com.platform.billing.controller;

import com.platform.shared.error.NotFoundException;
import com.platform.shared.error.ConflictException;
import com.platform.shared.error.UpstreamServiceException;

import com.platform.billing.config.SecurityConfig;
import com.platform.billing.dto.CheckoutRequest;
import com.platform.billing.dto.CheckoutResponse;
import com.platform.billing.dto.PlanResponse;
import com.platform.billing.dto.SubscriptionResponse;
import com.platform.billing.service.BillingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BillingController.class)
@Import(SecurityConfig.class)
class BillingControllerTest {

    @Autowired MockMvc mockMvc;
    @MockBean BillingService billingService;

    private final UUID tenantId = UUID.randomUUID();

    private PlanResponse pro() {
        return new PlanResponse(UUID.randomUUID(), "pro", "Pro", new BigDecimal("29.99"), new BigDecimal("299.90"),
                10000L, 10, 5, List.of("fleet", "bookings"));
    }

    private SubscriptionResponse subscription() {
        return new SubscriptionResponse(UUID.randomUUID(), tenantId, pro(), "ACTIVE", null, null, null, "pi_1");
    }

    @Test
    void listPlans() throws Exception {
        when(billingService.listPlans()).thenReturn(List.of(pro()));

        mockMvc.perform(get("/billing/plans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].priceMonthly").value(29.99))
                .andExpect(jsonPath("$[0].features[1]").value("bookings"));
    }

    @Test
    void getSubscription() throws Exception {
        when(billingService.getSubscription(tenantId)).thenReturn(subscription());

        mockMvc.perform(get("/billing/subscriptions/{tenantId}", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan.name").value("pro"));
    }

    @Test
    void checkout_withoutEmailHeader_usesDefaultEmail() throws Exception {
        when(billingService.checkout(eq(tenantId), eq("tenant@platform.com"), any()))
                .thenReturn(new CheckoutResponse("secret", "pi_1", "pro", 2999L, "usd", "pk"));

        mockMvc.perform(post("/billing/checkout")
                        .header("X-Tenant-Id", tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planName\":\"pro\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(2999));

        verify(billingService).checkout(tenantId, "tenant@platform.com", new CheckoutRequest("pro", null, null));
    }

    @Test
    void checkout_withEmailHeader_usesIt() throws Exception {
        mockMvc.perform(post("/billing/checkout")
                        .header("X-Tenant-Id", tenantId.toString())
                        .header("X-Tenant-Email", "owner@acme.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planName\":\"pro\"}"))
                .andExpect(status().isOk());

        verify(billingService).checkout(eq(tenantId), eq("owner@acme.com"), any());
    }

    @Test
    void checkout_withoutTenantHeader_returns400() throws Exception {
        mockMvc.perform(post("/billing/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planName\":\"pro\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(billingService);
    }

    @Test
    void checkout_blankPlan_returns400() throws Exception {
        mockMvc.perform(post("/billing/checkout")
                        .header("X-Tenant-Id", tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planName\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void activate_passesParams() throws Exception {
        when(billingService.activatePlan(tenantId, "pi_1", "pro")).thenReturn(subscription());

        mockMvc.perform(post("/billing/activate")
                        .header("X-Tenant-Id", tenantId.toString())
                        .param("paymentIntentId", "pi_1")
                        .param("planName", "pro"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stripePaymentIntentId").value("pi_1"));
    }

    @Test
    void allSubscriptions() throws Exception {
        when(billingService.getAllSubscriptions()).thenReturn(List.of(subscription(), subscription()));

        mockMvc.perform(get("/billing/subscriptions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void adminOverride_requiresAdminType() throws Exception {
        when(billingService.overridePlan(tenantId, "pro")).thenReturn(subscription());

        mockMvc.perform(post("/billing/admin/subscriptions/{tenantId}/override", tenantId)
                        .param("planName", "pro").header("X-User-Type", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan.name").value("pro"));

        mockMvc.perform(post("/billing/admin/subscriptions/{tenantId}/override", tenantId)
                        .param("planName", "pro").header("X-User-Type", "USER"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/billing/admin/subscriptions/{tenantId}/override", tenantId)
                        .param("planName", "pro"))
                .andExpect(status().isForbidden());
        verify(billingService, times(1)).overridePlan(any(), any());
    }

    // --- BUG-GEN-01: respuestas de error (ProblemDetail) ---

    @Test
    void unknownSubscription_returns404() throws Exception {
        when(billingService.getSubscription(tenantId)).thenThrow(new NotFoundException("Subscription not found for tenant: " + tenantId));

        mockMvc.perform(get("/billing/subscriptions/{tenantId}", tenantId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Subscription not found for tenant: " + tenantId));
    }

    @Test
    void reusedPayment_returns409() throws Exception {
        when(billingService.activatePlan(tenantId, "pi_1", "pro")).thenThrow(new ConflictException("Payment already applied"));

        mockMvc.perform(post("/billing/activate").header("X-Tenant-Id", tenantId.toString())
                        .param("paymentIntentId", "pi_1").param("planName", "pro"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Payment already applied"));
    }

    @Test
    void invalidPayment_returns400() throws Exception {
        when(billingService.activatePlan(tenantId, "pi_1", "pro")).thenThrow(new IllegalArgumentException("Payment is not valid for this plan"));

        mockMvc.perform(post("/billing/activate").header("X-Tenant-Id", tenantId.toString())
                        .param("paymentIntentId", "pi_1").param("planName", "pro"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Payment is not valid for this plan"));
    }

    @Test
    void stripeDown_returns502() throws Exception {
        when(billingService.activatePlan(tenantId, "pi_1", "pro"))
                .thenThrow(new UpstreamServiceException("Could not verify payment with Stripe", new RuntimeException("api key sk_live_x")));

        mockMvc.perform(post("/billing/activate").header("X-Tenant-Id", tenantId.toString())
                        .param("paymentIntentId", "pi_1").param("planName", "pro"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("Could not verify payment with Stripe"));
    }

    @Test
    void overrideWithoutAdmin_returns403AsProblem() throws Exception {
        mockMvc.perform(post("/billing/admin/subscriptions/{tenantId}/override", tenantId).param("planName", "pro"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Platform admin required"));
    }
}
