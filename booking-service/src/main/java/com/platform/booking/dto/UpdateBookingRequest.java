package com.platform.booking.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record UpdateBookingRequest(
        OffsetDateTime startDate,
        OffsetDateTime endDate,
        String pickupLocation,
        String returnLocation,
        BigDecimal totalAmount,
        BigDecimal depositAmount,
        String notes,
        String internalNotes
) {}
