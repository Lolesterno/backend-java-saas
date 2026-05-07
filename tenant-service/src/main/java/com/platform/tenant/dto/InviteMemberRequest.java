package com.platform.tenant.dto;

import jakarta.validation.constraints.NotBlank;

public record InviteMemberRequest(
        @NotBlank String userId,
        String role
) {
}
