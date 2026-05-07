package com.platform.gateway.filter;

import com.platform.gateway.client.TenantServiceClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class TenantResolutionFilter implements GlobalFilter, Ordered {

    private final TenantServiceClient tenantServiceClient;

    private static final List<String> SKIP_HOSTS = List.of("localhost", "127.0.0.1");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String host = exchange.getRequest().getHeaders().getFirst("Host");

        if (host == null) return chain.filter(exchange);

        String subdomain = extractSubdomain(host);

        if (subdomain == null || SKIP_HOSTS.contains(host.split(":")[0])) {
            return chain.filter(exchange);
        }

        return tenantServiceClient.getBySlug(subdomain)
                .flatMap(tenant -> {
                    if (tenant == null || tenant.id() == null) {
                        return chain.filter(exchange);
                    }

                    ServerHttpRequest mutated =  exchange.getRequest().mutate()
                            .header("X-Tenant-Id", tenant.id())
                            .header("X-Tenant-Slug", subdomain)
                            .header("X-Schema-Name", "tenant_" + tenant.id().replace("-", "_"))
                            .build();

                    log.debug("Resolved tenant {} for slug {}", tenant.id(), subdomain);
                    return chain.filter(exchange.mutate().request(mutated).build());
                })
                .onErrorResume(e -> {
                    log.warn("Could not resolve tenant for slug {}: {}", subdomain, e.getMessage());
                    return chain.filter(exchange);
                });
    }

    private String extractSubdomain(String host) {
        String hostname = host.split(":")[0];
        String[] parts = hostname.split("\\.");
        if (parts.length >= 3) {
            return parts[0];
        }
        return null;
    }

    @Override
    public int getOrder() {
        return -2;
    }

}
