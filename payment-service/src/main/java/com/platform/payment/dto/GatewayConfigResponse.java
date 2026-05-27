package com.platform.payment.dto;

public record GatewayConfigResponse(
        String gatewayType,
        String publicKey,
        String mode,
        boolean active,
        boolean configured
) {
}
