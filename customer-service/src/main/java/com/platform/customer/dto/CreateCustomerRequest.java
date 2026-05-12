package com.platform.customer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import java.time.LocalDate;

public record CreateCustomerRequest(
        @NotBlank String firstName,
        @NotBlank String lastName,
        @Email @NotBlank String email,
        @NotBlank String phone,
        String documentType,
        @NotBlank String documentNumber,
        String licenseNumber,
        LocalDate licenseExpiry,
        String address,
        String notes
) {}
