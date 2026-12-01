package com.platform.auth.controller;

import com.platform.auth.domain.AdminUser;
import com.platform.auth.dto.AdminLoginRequest;
import com.platform.auth.dto.AdminLoginResponse;
import com.platform.auth.dto.CreateAdminRequest;
import com.platform.auth.repository.AdminUserRepository;
import com.platform.auth.service.AdminAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/admin/auth")
@RequiredArgsConstructor
@Slf4j
public class AdminAuthController {

    private final AdminAuthService adminAuthService;
    private final PasswordEncoder passwordEncoder;
    private final AdminUserRepository adminUserRepository;

    @PostMapping("/login")
    public ResponseEntity<AdminLoginResponse> login(
            @Valid @RequestBody AdminLoginRequest request
            ) {
        return ResponseEntity.ok(adminAuthService.login(request));
    }

    @PostMapping("/admins")
    public ResponseEntity<Map<String, Object>> createAdmin(
            @Valid @RequestBody CreateAdminRequest request,
            @AuthenticationPrincipal AdminUser currentAdmin
            ) {
        // createdBy sale del token autenticado, no de una cabecera que el cliente pueda falsificar
        AdminUser admin = adminAuthService.createAdmin(request, currentAdmin.getId());
        return ResponseEntity.ok(Map.of(
                "id", admin.getId(),
                "name", admin.getName(),
                "email", admin.getEmail(),
                "role", admin.getRole()
        ));
    }

    @GetMapping("/admins")
    public ResponseEntity<List<Map<String, Object>>> listAdmins() {
        return ResponseEntity.ok(
          adminAuthService.listAdmins().stream()
                  .map(a -> Map.<String, Object>of(
                          "id", a.getId(),
                          "name", a.getName(),
                          "email", a.getEmail(),
                          "role", a.getRole(),
                          "active", a.isActive()
                  ))
                  .toList()
        );
    }

}
