package com.platform.tenant.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TenantResponse(
        UUID id,
        String name,
        String slug,
        String plan,
        boolean active,
        UUID ownerId,
        OffsetDateTime createdAt
) {
}
