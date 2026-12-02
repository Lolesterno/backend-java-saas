package com.platform.gateway.filter;

import com.platform.gateway.client.AuthServiceClient;
import com.platform.shared.tenant.TenantIds;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class AuthenticationFilter implements GlobalFilter, Ordered {

    private final AuthServiceClient authServiceClient;

    private static final List<String> PUBLIC_PATHS = List.of(
            "/api/v1/auth/register",
            "/api/v1/auth/login",
            "/api/v1/auth/refresh",
            "/api/v1/admin/auth/login",
            "/actuator/health",
            "/ws/meet"
    );

    /** Rutas del panel de plataforma: solo tokens de administrador (type=ADMIN). */
    static final String ADMIN_PREFIX = "/api/v1/admin/";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();

        if (PUBLIC_PATHS.stream().anyMatch(path::startsWith)) {
            return chain.filter(exchange);
        }

        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        String apiKey = exchange.getRequest().getHeaders().getFirst("X-API-Key");

        Mono<AuthServiceClient.ValidateResponse> validation;
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            validation = authServiceClient.validateToken(authHeader.substring(7));
        } else if (apiKey != null && !apiKey.isBlank()) {
            // Tenant resuelto por subdominio (TenantResolutionFilter) o indicado por el cliente
            String tenantId = exchange.getRequest().getHeaders().getFirst(TenantIds.HEADER);
            if (!TenantIds.isValid(tenantId)) {
                log.warn("API key without a valid tenant for path: {}", path);
                return reject(exchange, HttpStatus.UNAUTHORIZED);
            }
            validation = authServiceClient.validateApiKey(apiKey, tenantId);
        } else {
            return reject(exchange, HttpStatus.UNAUTHORIZED);
        }

        return validation.flatMap(response -> {
            if (!response.valid()) {
                log.warn("Invalid Token/apikey for path: {}", path);
                return reject(exchange, HttpStatus.UNAUTHORIZED);
            }
            if (path.startsWith(ADMIN_PREFIX) && !"ADMIN".equals(response.type())) {
                log.warn("Non-admin identity tried to access admin path: {}", path);
                return reject(exchange, HttpStatus.FORBIDDEN);
            }

            ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                    .headers(h -> {
                        setOrRemove(h, "X-User-Id", response.userId());
                        setOrRemove(h, TenantIds.HEADER, response.tenantId());
                        setOrRemove(h, "X-User-Role", response.role());
                        setOrRemove(h, "X-User-Type", response.type());
                    })
                    .build();

            return chain.filter(exchange.mutate().request(mutatedRequest).build());
        });
    }

    /** Sobrescribe la cabecera con el valor del token; si el token no lo trae (p. ej. tenant de un admin) la elimina. */
    private static void setOrRemove(HttpHeaders headers, String name, String value) {
        if (value == null) {
            headers.remove(name);
        } else {
            headers.set(name, value);
        }
    }

    private static Mono<Void> reject(ServerWebExchange exchange, HttpStatus status) {
        exchange.getResponse().setStatusCode(status);
        return exchange.getResponse().setComplete();
    }

    @Override
    public int getOrder() {
        return 0;
    }
}
