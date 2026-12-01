package com.platform.gateway.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.AntPathMatcher;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Valida la tabla de rutas declarada en application-dev.yml y application-prod.yaml sin levantar el gateway.
 */
class GatewayRoutesConfigTest {

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> routes(String file) throws Exception {
        try (InputStream in = GatewayRoutesConfigTest.class.getResourceAsStream("/" + file)) {
            Map<String, Object> yaml = new Yaml().load(in);
            Map<String, Object> gateway = (Map<String, Object>) ((Map<String, Object>)
                    ((Map<String, Object>) yaml.get("spring")).get("cloud")).get("gateway");
            return (List<Map<String, Object>>) gateway.get("routes");
        }
    }

    private static String pathPattern(Map<String, Object> route) {
        @SuppressWarnings("unchecked")
        List<String> predicates = (List<String>) route.get("predicates");
        return predicates.stream().filter(p -> p.startsWith("Path=")).findFirst()
                .map(p -> p.substring("Path=".length())).orElse("");
    }

    /** Igual que Spring Cloud Gateway con el mismo order: gana la primera ruta declarada que coincide. */
    private static String resolve(List<Map<String, Object>> routes, String path) {
        return routes.stream().filter(r -> MATCHER.match(pathPattern(r), path))
                .map(r -> (String) r.get("id")).findFirst().orElse("<none>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"application-dev.yml", "application-prod.yaml"})
    void everyBackendServiceHasARoute(String file) throws Exception {
        assertThat(routes(file)).extracting(r -> (String) r.get("id")).contains(
                "auth-service", "admin-auth", "tenant-service", "billing-service", "payment-service",
                "fleet-service", "customer-service", "booking-service", "meet-service", "admin-service");
    }

    @ParameterizedTest
    @ValueSource(strings = {"application-dev.yml", "application-prod.yaml"})
    @SuppressWarnings("unchecked")
    void everyRouteStripsTheApiPrefix(String file) throws Exception {
        assertThat(routes(file)).allSatisfy(r -> {
            assertThat(pathPattern(r)).startsWith("/api/v1/");
            assertThat((List<Object>) r.get("filters")).contains("StripPrefix=2");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"application-dev.yml", "application-prod.yaml"})
    @DisplayName("BUG-GW-05 corregido: no hay dos rutas con el mismo Path")
    void pathPredicatesAreUnique(String file) throws Exception {
        Map<String, List<Object>> byPath = routes(file).stream()
                .collect(Collectors.groupingBy(GatewayRoutesConfigTest::pathPattern,
                        Collectors.mapping(r -> r.get("id"), Collectors.toList())));

        assertThat(byPath).allSatisfy((path, ids) -> assertThat(ids).as(path).hasSize(1));
    }

    @ParameterizedTest(name = "{0}: {1} -> {2}")
    @CsvSource({
            "application-dev.yml,  /api/v1/admin/auth/login,          admin-auth",
            "application-dev.yml,  /api/v1/admin/auth/admins,         admin-auth",
            "application-dev.yml,  /api/v1/admin/metrics,             admin-service",
            "application-dev.yml,  /api/v1/admin/tenants/t1/status,   admin-service",
            "application-dev.yml,  /api/v1/auth/login,                auth-service",
            "application-dev.yml,  /api/v1/bookings/,                 booking-service",
            "application-prod.yaml, /api/v1/admin/auth/login,         admin-auth",
            "application-prod.yaml, /api/v1/admin/subscriptions,      admin-service",
            "application-prod.yaml, /api/v1/payments/intent,          payment-service"})
    void pathsResolveToTheExpectedService(String file, String path, String expectedRoute) throws Exception {
        assertThat(resolve(routes(file), path)).isEqualTo(expectedRoute);
    }
}
