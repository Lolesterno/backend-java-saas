package com.platform.gateway.filter;

import com.platform.gateway.client.TenantServiceClient;
import com.platform.gateway.client.TenantServiceClient.TenantInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TenantResolutionFilterTest {

    @Mock
    TenantServiceClient tenantServiceClient;

    private TenantResolutionFilter filter;
    private final AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
    private final GatewayFilterChain chain = exchange -> {
        forwarded.set(exchange);
        return Mono.empty();
    };

    @BeforeEach
    void setUp() {
        filter = new TenantResolutionFilter(tenantServiceClient);
    }

    private MockServerWebExchange withHost(String host) {
        return MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/fleet/vehicles").header("Host", host));
    }

    @Test
    void missingHostHeader_isForwardedWithoutLookup() {
        filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/fleet/vehicles")), chain).block();

        assertThat(forwarded.get()).isNotNull();
        verifyNoInteractions(tenantServiceClient);
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost:8080", "127.0.0.1:8080", "lvh.me:3000", "platform.com"})
    void hostsWithoutSubdomain_areForwardedWithoutLookup(String host) {
        filter.filter(withHost(host), chain).block();

        assertThat(forwarded.get()).isNotNull();
        verifyNoInteractions(tenantServiceClient);
    }

    @Test
    void subdomain_isResolvedAndTenantHeadersInjected() {
        String tenantId = "123e4567-e89b-12d3-a456-426614174000";
        when(tenantServiceClient.getBySlug("acme"))
                .thenReturn(Mono.just(new TenantInfo(tenantId, "Acme", "acme", "pro")));

        filter.filter(withHost("acme.lvh.me:3000"), chain).block();

        var headers = forwarded.get().getRequest().getHeaders();
        assertThat(headers.getFirst("X-Tenant-Id")).isEqualTo(tenantId);
        assertThat(headers.getFirst("X-Tenant-Slug")).isEqualTo("acme");
        assertThat(headers.getFirst("X-Schema-Name")).isEqualTo("tenant_123e4567_e89b_12d3_a456_426614174000");
    }

    @Test
    void tenantWithoutId_isForwardedUnchanged() {
        when(tenantServiceClient.getBySlug("acme")).thenReturn(Mono.just(new TenantInfo(null, "Acme", "acme", "pro")));

        filter.filter(withHost("acme.platform.com"), chain).block();

        assertThat(forwarded.get().getRequest().getHeaders().containsKey("X-Tenant-Id")).isFalse();
    }

    @Test
    void lookupError_isForwardedUnchanged() {
        when(tenantServiceClient.getBySlug(anyString())).thenReturn(Mono.error(new RuntimeException("down")));

        filter.filter(withHost("acme.platform.com"), chain).block();

        assertThat(forwarded.get()).isNotNull();
    }

    @Test
    void runsFirst() {
        assertThat(filter.getOrder()).isEqualTo(-2);
    }

    @Test
    @DisplayName("BUG-GW-02 corregido: un slug desconocido no descarta la petición")
    void unknownSlug_requestIsStillForwarded() {
        when(tenantServiceClient.getBySlug("ghost")).thenReturn(Mono.empty());

        filter.filter(withHost("ghost.platform.com"), chain).block(Duration.ofSeconds(2));

        assertThat(forwarded.get()).isNotNull();
    }

    @Test
    void unknownSlug_chainRunsExactlyOnce() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        GatewayFilterChain counting = exchange -> {
            calls.incrementAndGet();
            return Mono.empty();
        };
        when(tenantServiceClient.getBySlug("ghost")).thenReturn(Mono.empty());

        filter.filter(withHost("ghost.platform.com"), counting).block();

        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Un error aguas abajo no vuelve a ejecutar la cadena")
    void downstreamError_isNotRetried() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        GatewayFilterChain failing = exchange -> {
            calls.incrementAndGet();
            return Mono.error(new IllegalStateException("backend down"));
        };
        when(tenantServiceClient.getBySlug("acme"))
                .thenReturn(Mono.just(new TenantInfo("123e4567-e89b-12d3-a456-426614174000", "Acme", "acme", "pro")));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> filter.filter(withHost("acme.platform.com"), failing).block())
                .hasMessageContaining("backend down");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Las cabeceras internas que envía el cliente se eliminan")
    void internalHeadersFromClient_areStripped() {
        MockServerWebExchange ex = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/auth/login")
                .header("Host", "localhost:8080")
                .header("X-User-Id", "spoofed").header("X-User-Role", "OWNER").header("X-User-Type", "ADMIN")
                .header("X-Schema-Name", "public; DROP").header("X-Tenant-Slug", "x"));

        filter.filter(ex, chain).block();

        var headers = forwarded.get().getRequest().getHeaders();
        TenantResolutionFilter.INTERNAL_HEADERS.forEach(h -> assertThat(headers.containsKey(h)).as(h).isFalse());
    }

    @Test
    void tenantServiceReturningNonUuidId_isIgnored() {
        when(tenantServiceClient.getBySlug("acme")).thenReturn(Mono.just(new TenantInfo("x; DROP", "Acme", "acme", "pro")));

        filter.filter(withHost("acme.platform.com"), chain).block();

        assertThat(forwarded.get().getRequest().getHeaders().containsKey("X-Tenant-Id")).isFalse();
    }
}
