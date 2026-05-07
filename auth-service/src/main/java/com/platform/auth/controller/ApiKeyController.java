package com.platform.auth.controller;

import com.platform.auth.domain.User;
import com.platform.auth.dto.ApiKeyResponse;
import com.platform.auth.service.ApiKeyService;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/auth/apikeys")
@RequiredArgsConstructor
@Slf4j
public class ApiKeyController {

    private final ApiKeyService apiKeyService;

    @PostMapping("/create")
    public ResponseEntity<ApiKeyResponse> create(
            @AuthenticationPrincipal User user,
            @RequestParam @NotBlank String name,
            @RequestParam(defaultValue = "live") String environment
            ) {
        log.info("Params [{}, {}, {}]", user, name, environment);
        return ResponseEntity.ok(apiKeyService.create(user, name, environment));
    }

    @DeleteMapping("{id}")
    public ResponseEntity<Void> revoke(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
            ) {
        apiKeyService.revoke(id, user.getTenantId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/list")
    public ResponseEntity<List<ApiKeyResponse>> list(@AuthenticationPrincipal User user) {
        return ResponseEntity.ok(apiKeyService.list(user.getTenantId()));
    }

}
