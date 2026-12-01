package com.platform.payment.controller;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.UpstreamServiceException;

import com.platform.payment.config.TenantContext;
import com.platform.payment.dto.*;
import com.platform.payment.gateway.PaymentService;
import com.platform.payment.service.GatewayConfigService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Incluye el TenantInterceptor real registrado por WebConfig. */
@WebMvcTest({PaymentController.class, ConfigController.class})
class PaymentControllersTest {

    @Autowired MockMvc mockMvc;
    @MockBean PaymentService paymentService;
    @MockBean GatewayConfigService configService;

    private final String tenantId = UUID.randomUUID().toString();

    private ChargeResponse charge(String status) {
        return new ChargeResponse(UUID.randomUUID(), status, new BigDecimal("29.99"), "USD", null, null,
                null, null, "pi_1", OffsetDateTime.now());
    }

    @Test
    @DisplayName("X-Tenant-Id queda disponible en TenantContext durante la petición y se limpia después")
    void tenantHeader_populatesTenantContext() throws Exception {
        AtomicReference<String> seenTenant = new AtomicReference<>();
        AtomicReference<String> seenSchema = new AtomicReference<>();
        when(paymentService.createPaymentIntent(any())).thenAnswer(inv -> {
            seenTenant.set(TenantContext.getTenantId());
            seenSchema.set(TenantContext.getSchema());
            return new PaymentIntentResponse("pi_1", "secret", "requires_payment_method", 1000L, "usd");
        });

        mockMvc.perform(post("/payments/intent")
                        .header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10,\"currency\":\"USD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientSecret").value("secret"));

        assertThat(seenTenant.get()).isEqualTo(tenantId);
        assertThat(seenSchema.get()).isEqualTo("tenant_" + tenantId.replace("-", "_"));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void createIntent_missingAmount_returns400() throws Exception {
        mockMvc.perform(post("/payments/intent")
                        .header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"USD\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(paymentService);
    }

    @Test
    void confirm() throws Exception {
        when(paymentService.confirmPayment("pi_1")).thenReturn(charge("APPROVED"));

        mockMvc.perform(post("/payments/confirm/pi_1").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void refund_defaultReason() throws Exception {
        when(paymentService.refund("pi_1", "requested_by_customer")).thenReturn(charge("REVERSED"));

        mockMvc.perform(post("/payments/refund/pi_1").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVERSED"));
    }

    @Test
    void transactions() throws Exception {
        when(paymentService.listTransactions()).thenReturn(List.of(new TransactionResponse(
                UUID.randomUUID(), BigDecimal.TEN, "COP", "APPROVED", "4242", "VISA", null, null, null, null)));

        mockMvc.perform(get("/payments/transactions").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void configure_andGetConfig() throws Exception {
        GatewayConfigResponse cfg = new GatewayConfigResponse("STRIPE", "pk", "sandbox", true, true);
        when(configService.configure(any())).thenReturn(cfg);
        when(configService.getConfig()).thenReturn(cfg);

        mockMvc.perform(post("/payments/config")
                        .header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gatewayType\":\"STRIPE\",\"secretKey\":\"sk_test\",\"publicKey\":\"pk\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.secretKey").doesNotExist());

        mockMvc.perform(get("/payments/config").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gatewayType").value("STRIPE"));
    }

    @Test
    void configure_missingSecret_returns400() throws Exception {
        mockMvc.perform(post("/payments/config")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gatewayType\":\"STRIPE\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(configService);
    }

    // --- BUG-GEN-01: respuestas de error (ProblemDetail) ---

    @Test
    void idempotencyKeyInProgress_returns409() throws Exception {
        when(paymentService.createPaymentIntent(any()))
                .thenThrow(new ConflictException("A payment with this idempotency key is already being processed"));

        mockMvc.perform(post("/payments/intent")
                        .header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10,\"currency\":\"USD\",\"idempotencyKey\":\"k1\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A payment with this idempotency key is already being processed"));
    }

    @Test
    void stripeFailure_returns502WithoutStripeDetails() throws Exception {
        when(paymentService.confirmPayment("pi_1"))
                .thenThrow(new UpstreamServiceException("Failed to confirm payment", new RuntimeException("Invalid API Key provided: sk_live_123")));

        mockMvc.perform(post("/payments/confirm/pi_1").header("X-Tenant-Id", tenantId))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("Failed to confirm payment"));
    }
}
