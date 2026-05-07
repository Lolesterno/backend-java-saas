package com.platform.tenant.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record MemberResponse(
        UUID id,
        UUID userId,
        String role,
        OffsetDateTime invitedAt,
        OffsetDateTime joinedAt
) {
}
