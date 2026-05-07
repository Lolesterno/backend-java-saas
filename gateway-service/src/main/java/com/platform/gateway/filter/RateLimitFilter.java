package com.platform.gateway.filter;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.function.Supplier;

@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimitFilter implements GlobalFilter, Ordered {

    private final ProxyManager<String> proxyManager;

    @Value("${rate-limit.default-capacity}")
    private long capacity;

    @Value("${rate-limit.default-refill-tokens}")
    private long refillTokens;

    @Value("${rate-limit.default-refill-seconds}")
    private long refillSeconds;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String tenantId = exchange.getRequest().getHeaders().getFirst("X-Tenant-Id");
        String remoteIp = exchange.getRequest().getRemoteAddress() != null
                ? exchange.getRequest().getRemoteAddress().getAddress().getHostAddress()
                : "unknown";

        String bucketKey = tenantId != null
                ? "rate_limit:tenant" + tenantId
                : "rate_limit:ip" + remoteIp;

        Supplier<BucketConfiguration> configSupplier = () -> BucketConfiguration.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(capacity)
                        .refillGreedy(refillTokens, Duration.ofSeconds(refillSeconds))
                        .build())
                .build();

        var bucket = proxyManager.builder().build(bucketKey, configSupplier);

        return Mono.fromCallable(() -> bucket.tryConsume(1))
                .flatMap(consumed -> {
                    if (consumed) {
                        return chain.filter(exchange);
                    }
                    log.warn("Rate limit exceeded for key: {}", bucketKey);
                    exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
                    return exchange.getResponse().setComplete();
                });

    }

    @Override
    public int getOrder() {
        return -1;
    }

}
