package com.platform.booking.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record BookingResponse(
        UUID id,
        UUID vehicleId,
        UUID customerId,
        String status,
        OffsetDateTime startDate,
        OffsetDateTime endDate,
        String pickupLocation,
        String returnLocation,
        String rateType,
        BigDecimal rateAmount,
        BigDecimal totalAmount,
        String currency,
        BigDecimal depositAmount,
        String notes,
        String internalNotes,
        String source,
        String paymentStatus,
        UUID transactionId,
        OffsetDateTime createdAt
) {}
