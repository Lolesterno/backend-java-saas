package com.platform.fleet.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record VehicleResponse(
        UUID id,
        String type,
        String brand,
        String model,
        Integer year,
        String plate,
        String color,
        String vin,
        Integer seats,
        String transmission,
        String fuelType,
        BigDecimal dailyRate,
        BigDecimal hourlyRate,
        BigDecimal weeklyRate,
        BigDecimal monthlyRate,
        String status,
        String description,
        List<String> images,
        List<String> features,
        OffsetDateTime createdAt
) {
}
