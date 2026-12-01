package com.platform.gateway.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Clientes HTTP del gateway probados con un ExchangeFunction en memoria
 * (no hace falta levantar auth-service ni tenant-service).
 */
class GatewayClientsTest {

    private final AtomicReference<ClientRequest> lastRequest = new AtomicReference<>();

    private WebClient.Builder respondingWith(HttpStatus status, String json) {
        return WebClient.builder().exchangeFunction(request -> {
            lastRequest.set(request);
            return Mono.just(ClientResponse.create(status)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .body(json)
                    .build());
        });
    }

    @Nested
    class AuthClient {

        private AuthServiceClient client(WebClient.Builder builder) {
            AuthServiceClient client = new AuthServiceClient(builder);
            ReflectionTestUtils.setField(client, "authServiceUrl", "http://auth:8001");
            return client;
        }

        @Test
        void validateToken_callsValidateEndpointWithBearer() {
            var response = client(respondingWith(HttpStatus.OK,
                    "{\"valid\":true,\"userId\":\"u1\",\"tenantId\":\"t1\",\"role\":\"OWNER\",\"type\":\"USER\"}"))
                    .validateToken("jwt").block();

            assertThat(response).isEqualTo(new AuthServiceClient.ValidateResponse(true, "u1", "t1", "OWNER", "USER"));
            assertThat(lastRequest.get().url().toString()).isEqualTo("http://auth:8001/auth/validate");
            assertThat(lastRequest.get().headers().getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer jwt");
        }

        @Test
        void validateToken_serverError_isTreatedAsInvalid() {
            var response = client(respondingWith(HttpStatus.INTERNAL_SERVER_ERROR, "{}"))
                    .validateToken("jwt").block();

            assertThat(response.valid()).isFalse();
        }

        @Test
        void validateApiKey_serverError_isTreatedAsInvalid() {
            var response = client(respondingWith(HttpStatus.SERVICE_UNAVAILABLE, "{}"))
                    .validateApiKey("sk_live_x", "t1").block();

            assertThat(response.valid()).isFalse();
        }

        @Test
        @DisplayName("BUG-GW-03 corregido: la API key va a su endpoint con el tenant")
        void validateApiKey_usesApiKeyEndpoint() {
            var response = client(respondingWith(HttpStatus.OK,
                    "{\"valid\":true,\"userId\":\"u1\",\"tenantId\":\"t1\",\"role\":\"API_KEY\",\"type\":\"API_KEY\"}"))
                    .validateApiKey("sk_live_x", "t1").block();

            assertThat(response.type()).isEqualTo("API_KEY");
            assertThat(lastRequest.get().url().toString()).isEqualTo("http://auth:8001/auth/validate-api-key");
            assertThat(lastRequest.get().headers().getFirst("X-API-Key")).isEqualTo("sk_live_x");
            assertThat(lastRequest.get().headers().getFirst("X-Tenant-Id")).isEqualTo("t1");
            assertThat(lastRequest.get().headers().containsKey(HttpHeaders.AUTHORIZATION)).isFalse();
        }
    }

    @Nested
    class TenantClient {

        private TenantServiceClient client(WebClient.Builder builder, String baseUrl) {
            TenantServiceClient client = new TenantServiceClient(builder);
            ReflectionTestUtils.setField(client, "tenantServiceUrl", baseUrl);
            return client;
        }

        @Test
        void getBySlug_parsesTenant() {
            var tenant = client(respondingWith(HttpStatus.OK,
                    "{\"id\":\"t1\",\"name\":\"Acme\",\"slug\":\"acme\",\"plan\":\"pro\"}"), "http://tenant:8002/")
                    .getBySlug("acme").block();

            assertThat(tenant).isEqualTo(new TenantServiceClient.TenantInfo("t1", "Acme", "acme", "pro"));
        }

        @Test
        void getBySlug_notFound_returnsEmpty() {
            var tenant = client(respondingWith(HttpStatus.NOT_FOUND, "{}"), "http://tenant:8002/")
                    .getBySlug("ghost").block();

            assertThat(tenant).isNull();
        }

        @Test
        @DisplayName("BUG-GW-01 corregido: URL correcta con o sin '/' final en la configuración")
        void getBySlug_buildsUrlFromConfiguredBaseWithoutTrailingSlash() {
            client(respondingWith(HttpStatus.OK, "{\"id\":\"t1\"}"), "http://localhost:8002")
                    .getBySlug("acme").block();

            assertThat(lastRequest.get()).isNotNull();
            assertThat(lastRequest.get().url().toString()).isEqualTo("http://localhost:8002/tenants/by-slug/acme");

            client(respondingWith(HttpStatus.OK, "{\"id\":\"t1\"}"), "http://localhost:8002/")
                    .getBySlug("acme").block();
            assertThat(lastRequest.get().url().toString()).isEqualTo("http://localhost:8002/tenants/by-slug/acme");
        }
    }
}
