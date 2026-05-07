package com.platform.billing.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateSubscriptionRequest(
        @NotBlank String planName
) {
}
