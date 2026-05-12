package com.platform.fleet.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;

public record CreateVehicleRequest(
        @NotBlank String type,
        @NotBlank String brand,
        @NotBlank String model,
        @NotNull @Min(1900) @Max(2030) Integer year,
        @NotBlank String plate,
        String color,
        String vin,
        Integer seats,
        String transmission,
        String fuelType,
        BigDecimal dailyRate,
        BigDecimal hourlyRate,
        BigDecimal weeklyRate,
        BigDecimal monthlyRate,
        String description,
        List<String> images,
        List<String> features
) {}
