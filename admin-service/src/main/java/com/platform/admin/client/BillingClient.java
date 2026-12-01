package com.platform.admin.client;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class BillingClient {

    private final WebClient.Builder webClientBuilder;

    @Value("${services.billing}")
    private String billingServiceUrl;

    public List<Map<String, Object>> getAllSubscriptions() {
        try {
            return webClientBuilder.build()
                    .get()
                    .uri(billingServiceUrl + "/billing/subscriptions")
                    .retrieve()
                    .bodyToMono(new ParameterizedTypeReference<List<Map<String, Object>>>() {
                    })
                    .block();
        } catch (Exception e) {
            log.error("Error fetching subscriptions: {}", e.getMessage());
            return List.of();
        }
    }

    public List<Map<String, Object>> getAllPlans() {
        try {
            return webClientBuilder.build()
                    .get()
                    .uri(billingServiceUrl + "/billing/plans")
                    .retrieve()
                    .bodyToMono(new ParameterizedTypeReference<List<Map<String, Object>>>() {
                    })
                    .block();
        } catch (Exception e) {
            log.error("Error fetching plans: {}", e.getMessage());
            return List.of();
        }
    }

    public Map<String, Object> updatePlan(String planId, Map<String, Object> updates) {
        try {
            return webClientBuilder.build()
                    .put()
                    .uri(billingServiceUrl + "/billing/plans/" + planId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(updates)
                    .retrieve()
                    .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {
                    })
                    .block();
        } catch (Exception e) {
            log.error("Error updating plan {}: {}", planId, e.getMessage());
            return null;
        }
    }

    public void overrideSubscriptionPlan(String tenantId, String planName) {
        try {
            webClientBuilder.build()
                    .post()
                    // Endpoint de override sin pago: /billing/activate exige un PaymentIntent real (BUG-BIL-01)
                    .uri(billingServiceUrl + "/billing/admin/subscriptions/{tenantId}/override?planName={planName}",
                            tenantId, planName)
                    .header("X-User-Type", "ADMIN")
                    .retrieve()
                    .bodyToMono(Void.class)
                    .block();
        } catch (Exception e) {
            log.error("Error overriding plan for tenant {}: {}", tenantId, e.getMessage());
            throw new RuntimeException("Failed to override plan: " + e.getMessage());
        }
    }

}
