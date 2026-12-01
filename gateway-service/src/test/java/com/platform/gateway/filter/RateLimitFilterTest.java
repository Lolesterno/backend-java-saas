package com.platform.gateway.filter;

import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.distributed.proxy.RemoteBucketBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimitFilterTest {

    @Mock ProxyManager<String> proxyManager;
    @Mock RemoteBucketBuilder<String> bucketBuilder;
    @Mock BucketProxy bucket;

    private RateLimitFilter filter;
    private final AtomicBoolean forwarded = new AtomicBoolean(false);
    private final GatewayFilterChain chain = exchange -> {
        forwarded.set(true);
        return Mono.empty();
    };

    @BeforeEach
    void setUp() {
        filter = new RateLimitFilter(proxyManager);
        ReflectionTestUtils.setField(filter, "capacity", 100L);
        ReflectionTestUtils.setField(filter, "refillTokens", 100L);
        ReflectionTestUtils.setField(filter, "refillSeconds", 60L);
        when(proxyManager.builder()).thenReturn(bucketBuilder);
    }

    @Test
    void underLimit_requestIsForwarded() {
        when(bucketBuilder.build(anyString(), any(Supplier.class))).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(true);
        MockServerWebExchange ex = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/fleet/vehicles"));

        filter.filter(ex, chain).block();

        assertThat(forwarded).isTrue();
        assertThat(ex.getResponse().getStatusCode()).isNull();
    }

    @Test
    void overLimit_returns429() {
        when(bucketBuilder.build(anyString(), any(Supplier.class))).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(false);
        MockServerWebExchange ex = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/fleet/vehicles"));

        filter.filter(ex, chain).block();

        assertThat(forwarded).isFalse();
        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void bucketIsPerTenantWhenTenantHeaderPresent() {
        when(bucketBuilder.build(eq("rate_limit:tenanttenant-1"), any(Supplier.class))).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(true);

        filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/x")
                .header("X-Tenant-Id", "tenant-1")
                .remoteAddress(new InetSocketAddress("10.0.0.1", 5555))), chain).block();

        assertThat(forwarded).isTrue();
    }

    @Test
    void bucketIsPerIpWithoutTenant() {
        when(bucketBuilder.build(eq("rate_limit:ip10.0.0.1"), any(Supplier.class))).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(true);

        filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/x")
                .remoteAddress(new InetSocketAddress("10.0.0.1", 5555))), chain).block();

        assertThat(forwarded).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void bucketConfigurationUsesConfiguredCapacity() {
        ArgumentCaptor<Supplier<BucketConfiguration>> captor = ArgumentCaptor.forClass(Supplier.class);
        when(bucketBuilder.build(anyString(), captor.capture())).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(true);

        filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/x")), chain).block();

        var bandwidth = captor.getValue().get().getBandwidths()[0];
        assertThat(bandwidth.getCapacity()).isEqualTo(100L);
        assertThat(bandwidth.getRefillTokens()).isEqualTo(100L);
        assertThat(bandwidth.getRefillPeriodNanos()).isEqualTo(60_000_000_000L);
    }
}
