package com.platform.gateway.filter;

import com.platform.shared.security.InternalToken;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Añade {@link InternalToken#HEADER} a todas las peticiones que el gateway reenvía a los servicios.
 * Siempre descarta el que mande el cliente. Va después de AuthenticationFilter (orden 0).
 */
@Slf4j
@Component
public class InternalTokenRelayFilter implements GlobalFilter, Ordered {

    private final String token;

    public InternalTokenRelayFilter(@Value("${" + InternalToken.PROPERTY + ":}") String token) {
        this.token = token;
        if (token == null || token.isBlank()) {
            log.warn("{} is not set: services will reject proxied requests if they require it", InternalToken.PROPERTY);
        }
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerWebExchange mutated = exchange.mutate()
                .request(r -> r.headers(h -> {
                    h.remove(InternalToken.HEADER);
                    if (token != null && !token.isBlank()) {
                        h.set(InternalToken.HEADER, token);
                    }
                }))
                .build();
        return chain.filter(mutated);
    }

    @Override
    public int getOrder() {
        return 1;
    }
}
