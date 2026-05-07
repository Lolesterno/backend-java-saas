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

    public record ValidateResponse(
            boolean valid,
            String userId,
            String tenantId,
            String role
    ) {}

    public Mono<ValidateResponse> validateToken(String token) {
        return webClientBuilder.build()
                .get()
                .uri(authServiceUrl + "/auth/validate")
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .bodyToMono(ValidateResponse.class)
                .onErrorResume(e -> {
                    log.error("Error validating token with auth-service: {}", e.getMessage());
                    return Mono.just(new ValidateResponse(false, null, null, null));
                });
    }

    public Mono<ValidateResponse> validateApiKey(String apikey) {
        return webClientBuilder.build()
                .get()
                .uri(authServiceUrl + "/auth/validate")
                .header("Authorization", "Bearer " + apikey)
                .retrieve()
                .bodyToMono(ValidateResponse.class)
                .onErrorResume(e -> {
                    log.error("Error validating api key with auth-service: {}", e.getMessage());
                    return Mono.just(new ValidateResponse(false, null, null, null));
                });
    }
}
