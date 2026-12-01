package com.platform.auth.controller;

import com.platform.auth.domain.User;
import com.platform.auth.dto.*;
import com.platform.auth.service.ApiKeyService;
import com.platform.auth.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final ApiKeyService apiKeyService;

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.ok(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader("Authorization") String authHeader,
            @AuthenticationPrincipal User user
            ) {

        authService.logout(extractToken(authHeader), user.getId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/validate")
    public ResponseEntity<ValidateResponse> validate(
            @RequestHeader("Authorization") String authHeader
    ) {

        return ResponseEntity.ok(authService.validate(extractToken(authHeader)));
    }

    /** Usado por el gateway para autenticar integraciones que envían X-API-Key (BUG-GW-03). */
    @GetMapping("/validate-api-key")
    public ResponseEntity<ValidateResponse> validateApiKey(
            @RequestHeader("X-API-Key") String apiKey,
            @RequestHeader("X-Tenant-Id") UUID tenantId
    ) {
        return ResponseEntity.ok(apiKeyService.validate(apiKey, tenantId));
    }

    private String extractToken(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7);
        }

        return authHeader;
    }

}

