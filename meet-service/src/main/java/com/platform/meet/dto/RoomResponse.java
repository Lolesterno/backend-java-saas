package com.platform.meet.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RoomResponse(
        UUID id,
        String name,
        String hostname,
        String status,
        OffsetDateTime startedAt,
        OffsetDateTime endedAt,
        Integer participantCount
) {
}
