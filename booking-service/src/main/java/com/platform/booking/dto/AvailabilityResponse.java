package com.platform.booking.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AvailabilityResponse(
        UUID vehicleId,
        boolean available,
        String reason,
        OffsetDateTime nextAvailableFrom
) {}
