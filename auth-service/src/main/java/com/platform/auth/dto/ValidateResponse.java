package com.platform.auth.dto;

import java.util.UUID;

public record ValidateResponse(
        boolean valid,
        UUID userId,
        UUID tenantId,
        String role
) {
}
