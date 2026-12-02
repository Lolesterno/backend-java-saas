package com.platform.gateway.config;

import com.platform.shared.security.InternalToken;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class GatewayConfig {

    @Bean
    public WebClient.Builder webClientBuilder(@Value("${" + InternalToken.PROPERTY + ":}") String internalToken) {
        WebClient.Builder builder = WebClient.builder();
        if (!internalToken.isBlank()) {
            builder.defaultHeader(InternalToken.HEADER, internalToken);
        }
        return builder;
    }
}
