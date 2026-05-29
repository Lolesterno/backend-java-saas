package com.platform.billing.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record SubscriptionResponse(
        UUID id,
        UUID tenantId,
        PlanResponse plan,
        String status,
        OffsetDateTime currentPeriodStart,
        OffsetDateTime currentPeriodEnd,
        String stripeCustomerId,
        String stripePaymentIntentId
) {
}
