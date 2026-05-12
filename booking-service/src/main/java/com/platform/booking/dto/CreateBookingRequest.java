package com.platform.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record CreateBookingRequest(
        @NotNull UUID vehicleId,
        @NotNull UUID customerId,
        @NotNull OffsetDateTime startDate,
        @NotNull OffsetDateTime endDate,
        @NotBlank String rateType,
        @NotNull BigDecimal rateAmount,
        @NotNull BigDecimal totalAmount,
        String currency,
        BigDecimal depositAmount,
        String pickupLocation,
        String returnLocation,
        String notes,
        String internalNotes,
        String source
        ) {}
