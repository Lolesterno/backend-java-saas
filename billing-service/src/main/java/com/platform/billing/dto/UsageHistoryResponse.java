package com.platform.billing.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record UsageHistoryResponse(
        UUID id,
        String metric,
        Long quantity,
        String period,
        OffsetDateTime recordedAt
) {
}
