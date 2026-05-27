package com.platform.meet.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ChatMessageResponse(
        UUID id,
        String senderName,
        String message,
        OffsetDateTime sentAt
) {
}
