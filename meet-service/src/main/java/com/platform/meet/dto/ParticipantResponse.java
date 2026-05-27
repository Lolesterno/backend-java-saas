package com.platform.meet.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ParticipantResponse(
        UUID id,
        String name,
        String role,
        OffsetDateTime joinedAt,
        OffsetDateTime leftAt,
        Integer durationSeconds
) {
}
