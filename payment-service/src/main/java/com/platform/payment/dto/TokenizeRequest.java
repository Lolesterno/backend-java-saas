package com.platform.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TokenizeRequest(
        @NotBlank @Size(min = 13, max = 19) String cardNumber,
        @NotBlank @Pattern(regexp = "^(0[1-9]|1[0-2])$") String expiryMonth,
        @NotBlank @Pattern(regexp = "^\\d{4}$") String expiryYear,
        @NotBlank @Size(min = 3, max = 4) String cvv,
        @NotBlank String cardHolder
) {}
