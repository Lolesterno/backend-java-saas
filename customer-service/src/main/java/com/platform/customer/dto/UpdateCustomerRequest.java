package com.platform.customer.dto;

import java.time.LocalDate;

public record UpdateCustomerRequest(
        String firstName,
        String lastName,
        String phone,
        String licenseNumber,
        LocalDate licenseExpiry,
        Boolean licenseVerified,
        String address,
        String notes
) {}
