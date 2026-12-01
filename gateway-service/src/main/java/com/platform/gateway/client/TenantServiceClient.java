package com.platform.gateway.client;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

@Slf4j
@Component
@RequiredArgsConstructor
public class TenantServiceClient {

    private final WebClient.Builder webClientBuilder;

    @Value("${tenant-service.url}")
    private String tenantServiceUrl;

    public record TenantInfo(String id, String name, String slug, String plan) {}

    public Mono<TenantInfo> getBySlug(String slug) {
        return webClientBuilder.build()
                .get()
                .uri(baseUrl() + "/tenants/by-slug/{slug}", slug)
                .retrieve()
                .bodyToMono(TenantInfo.class)
                .onErrorResume(e -> {
                    log.warn("Tenant not found for slug {}: {}", slug, e.getMessage());
                    return Mono.empty();
                });
    }

    /** Admite la URL configurada con o sin '/' final (BUG-GW-01). */
    private String baseUrl() {
        return tenantServiceUrl.endsWith("/")
                ? tenantServiceUrl.substring(0, tenantServiceUrl.length() - 1)
                : tenantServiceUrl;
    }
}
