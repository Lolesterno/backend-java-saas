package com.platform.customer.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record CustomerResponse(
        UUID id,
        String firstName,
        String lastName,
        String fullName,
        String email,
        String phone,
        String documentType,
        String documentNumber,
        String licenseNumber,
        LocalDate licenseExpiry,
        boolean licenseVerified,
        String address,
        String notes,
        boolean active,
        OffsetDateTime createdAt
) {}
