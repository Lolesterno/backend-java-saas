package com.platform.auth.dto;

import java.util.UUID;

public record AdminLoginResponse(
        String accessToken,
        String refreshToken,
        UUID adminId,
        String name,
        String email,
        String role
) {
}
