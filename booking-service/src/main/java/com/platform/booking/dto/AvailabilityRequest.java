package com.platform.booking.dto;

import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AvailabilityRequest(
        @NotNull UUID vehicleId,
        @NotNull OffsetDateTime startDate,
        @NotNull OffsetDateTime endDate
        ) {}
