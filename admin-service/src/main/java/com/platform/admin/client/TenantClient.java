package com.platform.admin.client;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class TenantClient {

    private final WebClient.Builder webClientBuilder;

    @Value("${services.tenant}")
    private String tenantServiceUrl;

    public List<Map<String, Object>> getAllTenants() {
        try {
            return webClientBuilder.build()
                    .get()
                    .uri(tenantServiceUrl + "/tenants/all")
                    .retrieve()
                    .bodyToMono(new ParameterizedTypeReference<List<Map<String, Object>>>() {})
                    .block();
        } catch (Exception e) {
            log.error("Error fetching tenants: {}", e.getMessage());
            return List.of();
        }
    }

    public Map<String, Object> getTenantById(String id) {
        try {
            return webClientBuilder.build()
                    .get()
                    .uri(tenantServiceUrl + "/tenants/" + id)
                    .retrieve()
                    .bodyToMono(new ParameterizedTypeReference<Map<String,Object>>() {})
                    .block();
        } catch (Exception e) {
            log.error("Error fetching tenant {}: {}", id, e.getMessage());
            return null;
        }
    }

    public void toggleTenantStatus(String id, boolean active) {
        try {
            webClientBuilder.build()
                    .patch()
                    .uri(tenantServiceUrl + "/tenants/" + id + "/status?active=" + active)
                    .retrieve()
                    .bodyToMono(Void.class)
                    .block();
        } catch (Exception e) {
            log.error("Error toggling tenant {}: {}", id, e.getMessage());
        }
    }

}
