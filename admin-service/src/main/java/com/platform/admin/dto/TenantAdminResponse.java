package com.platform.admin.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TenantAdminResponse(
        UUID id,
        String name,
        String slug,
        String plan,
        boolean active,
        UUID ownerId,
        OffsetDateTime createdAt
) {
}
