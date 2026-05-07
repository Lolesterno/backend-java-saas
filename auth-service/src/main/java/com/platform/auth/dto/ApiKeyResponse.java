package com.platform.auth.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ApiKeyResponse(
        UUID id,
        String name,
        String environment,
        String key,
        OffsetDateTime createdAt
) {
}
