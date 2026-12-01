package com.platform.gateway.client;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

@Slf4j
@Component
@RequiredArgsConstructor
public class AuthServiceClient {

    private final WebClient.Builder webClientBuilder;

    @Value("${auth-service.url}")
    private String authServiceUrl;

    /**
     * @param type USER (token de dashboard), ADMIN (admin de plataforma) o API_KEY
     */
    public record ValidateResponse(
            boolean valid,
            String userId,
            String tenantId,
            String role,
            String type
    ) {
        public static ValidateResponse invalid() {
            return new ValidateResponse(false, null, null, null, null);
        }
    }

    public Mono<ValidateResponse> validateToken(String token) {
        return webClientBuilder.build()
                .get()
                .uri(authServiceUrl + "/auth/validate")
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .bodyToMono(ValidateResponse.class)
                .onErrorResume(e -> {
                    log.error("Error validating token with auth-service: {}", e.getMessage());
                    return Mono.just(ValidateResponse.invalid());
                });
    }

    /**
     * Las API keys se guardan en el schema de cada tenant, por eso la validación necesita el tenant
     * (resuelto por subdominio o enviado en X-Tenant-Id). Una key de otro tenant no existe en ese schema.
     */
    public Mono<ValidateResponse> validateApiKey(String apiKey, String tenantId) {
        return webClientBuilder.build()
                .get()
                .uri(authServiceUrl + "/auth/validate-api-key")
                .header("X-API-Key", apiKey)
                .header("X-Tenant-Id", tenantId)
                .retrieve()
                .bodyToMono(ValidateResponse.class)
                .onErrorResume(e -> {
                    log.error("Error validating api key with auth-service: {}", e.getMessage());
                    return Mono.just(ValidateResponse.invalid());
                });
    }
}
