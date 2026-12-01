package com.platform.auth.dto;

import java.util.UUID;

public record ValidateResponse(
        boolean valid,
        UUID userId,
        UUID tenantId,
        String role,
        /* USER (token de dashboard), ADMIN (admin de plataforma) o API_KEY */
        String type
) {
    public static ValidateResponse invalid() {
        return new ValidateResponse(false, null, null, null, null);
    }
}
