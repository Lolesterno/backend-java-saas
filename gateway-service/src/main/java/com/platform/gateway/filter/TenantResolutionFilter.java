package com.platform.gateway.filter;

import com.platform.gateway.client.TenantServiceClient;
import com.platform.gateway.client.TenantServiceClient.TenantInfo;
import com.platform.shared.tenant.TenantIds;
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
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class TenantResolutionFilter implements GlobalFilter, Ordered {

    private final TenantServiceClient tenantServiceClient;

    private static final List<String> SKIP_HOSTS = List.of("localhost", "127.0.0.1");

    /**
     * Cabeceras de identidad que solo puede fijar el gateway. Se eliminan las que mande el cliente;
     * AuthenticationFilter las vuelve a poner a partir del token validado.
     */
    static final List<String> INTERNAL_HEADERS =
            List.of("X-User-Id", "X-User-Role", "X-User-Type", "X-Schema-Name", "X-Tenant-Slug");

    @Override
    public Mono<Void> filter(ServerWebExchange original, GatewayFilterChain chain) {
        ServerWebExchange exchange = original.mutate()
                .request(r -> r.headers(h -> INTERNAL_HEADERS.forEach(h::remove)))
                .build();

        String host = exchange.getRequest().getHeaders().getFirst("Host");
        if (host == null) return chain.filter(exchange);

        String subdomain = extractSubdomain(host);
        if (subdomain == null || SKIP_HOSTS.contains(host.split(":")[0])) {
            return chain.filter(exchange);
        }

        // Si el tenant no existe o tenant-service falla, la petición sigue sin tenant (BUG-GW-02).
        // La cadena se ejecuta exactamente una vez: los errores aguas abajo no se reintentan.
        return tenantServiceClient.getBySlug(subdomain)
                .map(Optional::of)
                .onErrorResume(e -> {
                    log.warn("Could not resolve tenant for slug {}: {}", subdomain, e.getMessage());
                    return Mono.just(Optional.empty());
                })
                .defaultIfEmpty(Optional.empty())
                .flatMap(tenant -> chain.filter(withTenant(exchange, tenant, subdomain)));
    }

    private ServerWebExchange withTenant(ServerWebExchange exchange, Optional<TenantInfo> tenant, String subdomain) {
        if (tenant.isEmpty() || !TenantIds.isValid(tenant.get().id())) {
            return exchange;
        }
        String tenantId = tenant.get().id();
        ServerHttpRequest mutated = exchange.getRequest().mutate()
                .header(TenantIds.HEADER, tenantId)
                .header("X-Tenant-Slug", subdomain)
                .header("X-Schema-Name", TenantIds.schemaName(tenantId))
                .build();
        log.debug("Resolved tenant {} for slug {}", tenantId, subdomain);
        return exchange.mutate().request(mutated).build();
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
