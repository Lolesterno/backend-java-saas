package com.platform.gateway.filter;

import com.platform.gateway.client.AuthServiceClient;
import com.platform.gateway.client.AuthServiceClient.ValidateResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthenticationFilterTest {

    private static final String TENANT = "123e4567-e89b-12d3-a456-426614174000";

    @Mock
    AuthServiceClient authServiceClient;

    private AuthenticationFilter filter;
    private final AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
    private final GatewayFilterChain chain = exchange -> {
        forwarded.set(exchange);
        return Mono.empty();
    };

    @BeforeEach
    void setUp() {
        filter = new AuthenticationFilter(authServiceClient);
    }

    private MockServerWebExchange exchange(MockServerHttpRequest.BaseBuilder<?> request) {
        return MockServerWebExchange.from(request);
    }

    private static ValidateResponse user(String role) {
        return new ValidateResponse(true, "user-1", TENANT, role, "USER");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/refresh",
            "/api/v1/admin/auth/login", "/actuator/health"})
    void publicPaths_areForwardedWithoutValidation(String path) {
        filter.filter(exchange(MockServerHttpRequest.post(path)), chain).block();

        assertThat(forwarded.get()).isNotNull();
        verifyNoInteractions(authServiceClient);
    }

    @Test
    void missingCredentials_returns401() {
        MockServerWebExchange ex = exchange(MockServerHttpRequest.get("/api/v1/fleet/vehicles"));

        filter.filter(ex, chain).block();

        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(forwarded.get()).isNull();
    }

    @Test
    void bearerToken_isValidatedAndIdentityHeadersAreInjected() {
        when(authServiceClient.validateToken("jwt")).thenReturn(Mono.just(user("OWNER")));

        filter.filter(exchange(MockServerHttpRequest.get("/api/v1/fleet/vehicles")
                .header("Authorization", "Bearer jwt")), chain).block();

        var headers = forwarded.get().getRequest().getHeaders();
        assertThat(headers.getFirst("X-User-Id")).isEqualTo("user-1");
        assertThat(headers.getFirst("X-Tenant-Id")).isEqualTo(TENANT);
        assertThat(headers.getFirst("X-User-Role")).isEqualTo("OWNER");
        assertThat(headers.getFirst("X-User-Type")).isEqualTo("USER");
    }

    @Test
    @DisplayName("Las cabeceras de identidad enviadas por el cliente se sobrescriben con las del token")
    void spoofedIdentityHeaders_areOverwritten() {
        when(authServiceClient.validateToken("jwt")).thenReturn(Mono.just(user("MEMBER")));

        filter.filter(exchange(MockServerHttpRequest.get("/api/v1/fleet/vehicles")
                .header("Authorization", "Bearer jwt")
                .header("X-Tenant-Id", "victim-tenant")
                .header("X-User-Role", "OWNER")
                .header("X-User-Type", "ADMIN")), chain).block();

        var headers = forwarded.get().getRequest().getHeaders();
        assertThat(headers.get("X-Tenant-Id")).containsExactly(TENANT);
        assertThat(headers.get("X-User-Role")).containsExactly("MEMBER");
        assertThat(headers.get("X-User-Type")).containsExactly("USER");
    }

    @Test
    @DisplayName("BUG-GW-03 corregido: la API key se valida con el tenant de la petición")
    void apiKey_isValidatedWithTenant() {
        when(authServiceClient.validateApiKey("sk_live_abc", TENANT))
                .thenReturn(Mono.just(new ValidateResponse(true, "owner-1", TENANT, "API_KEY", "API_KEY")));

        filter.filter(exchange(MockServerHttpRequest.get("/api/v1/bookings/")
                .header("X-API-Key", "sk_live_abc")
                .header("X-Tenant-Id", TENANT)), chain).block();

        var headers = forwarded.get().getRequest().getHeaders();
        assertThat(headers.getFirst("X-User-Role")).isEqualTo("API_KEY");
        assertThat(headers.getFirst("X-User-Type")).isEqualTo("API_KEY");
        verify(authServiceClient, never()).validateToken(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-a-uuid", "x'; DROP TABLE api_keys; --"})
    void apiKey_withoutValidTenant_returns401WithoutCallingAuth(String tenant) {
        MockServerHttpRequest.BaseBuilder<?> req = MockServerHttpRequest.get("/api/v1/bookings/")
                .header("X-API-Key", "sk_live_abc");
        if (!tenant.isEmpty()) req.header("X-Tenant-Id", tenant);
        MockServerWebExchange ex = exchange(req);

        filter.filter(ex, chain).block();

        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        verifyNoInteractions(authServiceClient);
    }

    @Test
    void invalidCredentials_return401() {
        when(authServiceClient.validateToken("bad")).thenReturn(Mono.just(ValidateResponse.invalid()));
        MockServerWebExchange ex = exchange(MockServerHttpRequest.get("/api/v1/fleet/vehicles")
                .header("Authorization", "Bearer bad"));

        filter.filter(ex, chain).block();

        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(forwarded.get()).isNull();
    }

    @Test
    @DisplayName("Un token de tenant no puede usar el panel de plataforma (/api/v1/admin/**)")
    void adminPath_withTenantUserToken_returns403() {
        when(authServiceClient.validateToken("jwt")).thenReturn(Mono.just(user("OWNER")));
        MockServerWebExchange ex = exchange(MockServerHttpRequest.patch("/api/v1/admin/tenants/x/status")
                .header("Authorization", "Bearer jwt"));

        filter.filter(ex, chain).block();

        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(forwarded.get()).isNull();
    }

    @Test
    void adminPath_withApiKey_returns403() {
        when(authServiceClient.validateApiKey("sk_live_abc", TENANT))
                .thenReturn(Mono.just(new ValidateResponse(true, "owner-1", TENANT, "API_KEY", "API_KEY")));
        MockServerWebExchange ex = exchange(MockServerHttpRequest.get("/api/v1/admin/metrics")
                .header("X-API-Key", "sk_live_abc").header("X-Tenant-Id", TENANT));

        filter.filter(ex, chain).block();

        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("Token de admin: pasa a /api/v1/admin/** y sin X-Tenant-Id (el admin no tiene tenant)")
    void adminPath_withAdminToken_isForwardedWithoutTenantHeader() {
        when(authServiceClient.validateToken("admin-jwt"))
                .thenReturn(Mono.just(new ValidateResponse(true, "admin-1", null, "SUPER_ADMIN", "ADMIN")));

        filter.filter(exchange(MockServerHttpRequest.get("/api/v1/admin/metrics")
                .header("Authorization", "Bearer admin-jwt")
                .header("X-Tenant-Id", TENANT)), chain).block();

        var headers = forwarded.get().getRequest().getHeaders();
        assertThat(headers.containsKey("X-Tenant-Id")).isFalse();
        assertThat(headers.getFirst("X-User-Type")).isEqualTo("ADMIN");
        assertThat(headers.getFirst("X-User-Role")).isEqualTo("SUPER_ADMIN");
    }

    @Test
    void runsAfterTenantResolutionAndRateLimit() {
        assertThat(filter.getOrder()).isEqualTo(0);
        assertThat(new TenantResolutionFilter(null).getOrder()).isLessThan(filter.getOrder());
        assertThat(new RateLimitFilter(null).getOrder()).isLessThan(filter.getOrder());
    }

    @Test
    @DisplayName("BUG-GW-04 corregido: 'Authorization: Basic' sin API key responde 401")
    void nonBearerAuthorizationWithoutApiKey_returns401WithoutCallingAuth() {
        MockServerWebExchange ex = exchange(MockServerHttpRequest.get("/api/v1/fleet/vehicles")
                .header("Authorization", "Basic abc"));

        filter.filter(ex, chain).block();

        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        verifyNoInteractions(authServiceClient);
    }
}
