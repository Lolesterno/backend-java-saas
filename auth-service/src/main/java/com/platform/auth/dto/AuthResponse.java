package com.platform.auth.dto;

public record AuthResponse(
        String accessToken,
        String refreshToken
) {
}
