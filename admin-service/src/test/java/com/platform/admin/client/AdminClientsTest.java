package com.platform.admin.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdminClientsTest {

    private final AtomicReference<ClientRequest> lastRequest = new AtomicReference<>();

    private WebClient.Builder respondingWith(HttpStatus status, String json) {
        return WebClient.builder().exchangeFunction(request -> {
            lastRequest.set(request);
            return Mono.just(ClientResponse.create(status)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .body(json).build());
        });
    }

    @Nested
    class Tenants {

        private TenantClient client(WebClient.Builder builder) {
            TenantClient c = new TenantClient(builder);
            ReflectionTestUtils.setField(c, "tenantServiceUrl", "http://tenant:8002");
            return c;
        }

        @Test
        void getAllTenants_parsesList() {
            var tenants = client(respondingWith(HttpStatus.OK, "[{\"id\":\"t1\",\"active\":true}]")).getAllTenants();

            assertThat(tenants).hasSize(1);
            assertThat(tenants.get(0)).containsEntry("active", true);
        }

        @Test
        void getAllTenants_error_returnsEmptyList() {
            assertThat(client(respondingWith(HttpStatus.INTERNAL_SERVER_ERROR, "{}")).getAllTenants()).isEmpty();
        }

        @Test
        @DisplayName("BUG-ADM-01 corregido: usa GET /tenants/all")
        void getAllTenants_callsAllEndpoint() {
            client(respondingWith(HttpStatus.OK, "[]")).getAllTenants();

            assertThat(lastRequest.get().url().toString()).isEqualTo("http://tenant:8002/tenants/all");
        }

        @Test
        void getTenantById_andErrorReturnsNull() {
            assertThat(client(respondingWith(HttpStatus.OK, "{\"id\":\"t1\"}")).getTenantById("t1"))
                    .containsEntry("id", "t1");
            assertThat(lastRequest.get().url().toString()).isEqualTo("http://tenant:8002/tenants/t1");

            assertThat(client(respondingWith(HttpStatus.NOT_FOUND, "{}")).getTenantById("t2")).isNull();
        }

        @Test
        void toggleTenantStatus_patchesStatus() {
            client(respondingWith(HttpStatus.NO_CONTENT, "")).toggleTenantStatus("t1", false);

            assertThat(lastRequest.get().method()).isEqualTo(HttpMethod.PATCH);
            assertThat(lastRequest.get().url().toString()).isEqualTo("http://tenant:8002/tenants/t1/status?active=false");
        }
    }

    @Nested
    class Billing {

        private BillingClient client(WebClient.Builder builder) {
            BillingClient c = new BillingClient(builder);
            ReflectionTestUtils.setField(c, "billingServiceUrl", "http://billing:8003");
            return c;
        }

        @Test
        void subscriptionsAndPlans() {
            assertThat(client(respondingWith(HttpStatus.OK, "[{\"status\":\"ACTIVE\"}]")).getAllSubscriptions()).hasSize(1);
            assertThat(lastRequest.get().url().getPath()).isEqualTo("/billing/subscriptions");

            assertThat(client(respondingWith(HttpStatus.OK, "[{\"name\":\"pro\"}]")).getAllPlans()).hasSize(1);
            assertThat(lastRequest.get().url().getPath()).isEqualTo("/billing/plans");
        }

        @Test
        void errors_returnEmptyLists() {
            assertThat(client(respondingWith(HttpStatus.BAD_GATEWAY, "{}")).getAllSubscriptions()).isEmpty();
            assertThat(client(respondingWith(HttpStatus.BAD_GATEWAY, "{}")).getAllPlans()).isEmpty();
        }

        @Test
        void updatePlan_putsJson() {
            var result = client(respondingWith(HttpStatus.OK, "{\"id\":\"p1\"}")).updatePlan("p1", Map.of("maxMembers", 5));

            assertThat(result).containsEntry("id", "p1");
            assertThat(lastRequest.get().method()).isEqualTo(HttpMethod.PUT);
            assertThat(lastRequest.get().url().getPath()).isEqualTo("/billing/plans/p1");
        }

        @Test
        void updatePlan_error_returnsNull() {
            assertThat(client(respondingWith(HttpStatus.NOT_FOUND, "{}")).updatePlan("p1", Map.of())).isNull();
        }

        @Test
        void overridePlan_callsAdminOverrideEndpoint() {
            client(respondingWith(HttpStatus.OK, "{}")).overrideSubscriptionPlan("t1", "pro");

            ClientRequest req = lastRequest.get();
            assertThat(req.method()).isEqualTo(HttpMethod.POST);
            assertThat(req.url().toString())
                    .isEqualTo("http://billing:8003/billing/admin/subscriptions/t1/override?planName=pro");
            assertThat(req.headers().getFirst("X-User-Type")).isEqualTo("ADMIN");
        }

        @Test
        void overridePlan_error_isPropagated() {
            assertThatThrownBy(() -> client(respondingWith(HttpStatus.INTERNAL_SERVER_ERROR, "{}"))
                    .overrideSubscriptionPlan("t1", "pro"))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Failed to override plan");
        }
    }
}
