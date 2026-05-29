package com.platform.auth.service;

import com.platform.auth.domain.AdminUser;
import com.platform.auth.dto.AdminLoginRequest;
import com.platform.auth.dto.AdminLoginResponse;
import com.platform.auth.dto.CreateAdminRequest;
import com.platform.auth.repository.AdminUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAuthService {

    private final AdminUserRepository adminUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    @Transactional
    public AdminLoginResponse login(AdminLoginRequest request) {
        AdminUser admin = adminUserRepository
                .findByEmailAndActiveTrue(request.email())
                .orElseThrow(() -> new IllegalArgumentException("User not activate"));

        log.info("Admin info: {} ({})", admin.getEmail(), passwordEncoder.matches(request.password(), admin.getPassword()));

        if (!passwordEncoder.matches(request.password(), admin.getPassword())) {
            throw new IllegalArgumentException("Invalid password credentials");
        }

        admin.setLastLoginAt(OffsetDateTime.now());
        adminUserRepository.save(admin);

        String accessToken = jwtService.generateAdminToken(
                admin.getId(), admin.getEmail(), admin.getRole(), admin.getName()
        );

        String refreshToken = generateToken();

        log.info("Admin login: {} ({})", admin.getEmail(), admin.getRole());

        return new AdminLoginResponse(
                accessToken, refreshToken,
                admin.getId(), admin.getName(),
                admin.getEmail(), admin.getRole()
        );
    }

    @Transactional
    public AdminUser createAdmin(CreateAdminRequest request, UUID createdBy) {
        if (adminUserRepository.existsByEmail(request.email())) {
            throw new IllegalArgumentException("Email already Exists");
        }

        AdminUser admin = AdminUser.builder()
                .name(request.name())
                .email(request.email())
                .password(passwordEncoder.encode(request.password()))
                .role(request.role() != null ? request.role() : "ADMIN")
                .createdBy(createdBy)
                .build();

        return adminUserRepository.save(admin);
    }

    public List<AdminUser> listAdmins() {
        return adminUserRepository.findAll();
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
