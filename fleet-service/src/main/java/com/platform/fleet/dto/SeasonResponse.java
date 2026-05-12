package com.platform.fleet.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record SeasonResponse(
        UUID id,
        String name,
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal multiplier,
        boolean active
) {
}
