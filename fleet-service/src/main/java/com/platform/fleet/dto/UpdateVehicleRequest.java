package com.platform.fleet.dto;

import java.math.BigDecimal;
import java.util.List;

public record UpdateVehicleRequest(
        String brand,
        String model,
        String color,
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
        List<String> features
) {
}
