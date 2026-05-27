package com.platform.payment.dto;

import jakarta.validation.constraints.NotBlank;

public record ConfigurationGatewayRequest(
        @NotBlank String gatewayType,
        @NotBlank String secretKey,
        String publicKey,
        String webhookSecret,
        String mode
) {
}
