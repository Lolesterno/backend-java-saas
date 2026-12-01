package com.platform.auth.service;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.UnauthorizedException;

import com.platform.auth.domain.AdminUser;
import com.platform.auth.dto.AdminLoginRequest;
import com.platform.auth.dto.AdminLoginResponse;
import com.platform.auth.dto.CreateAdminRequest;
import com.platform.auth.repository.AdminUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminAuthServiceTest {

    @Mock AdminUserRepository adminUserRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtService jwtService;

    @InjectMocks AdminAuthService adminAuthService;

    private AdminUser admin() {
        return AdminUser.builder()
                .id(UUID.randomUUID())
                .email("admin@platform.com")
                .password("hash")
                .name("Ada")
                .role("SUPER_ADMIN")
                .active(true)
                .build();
    }

    @Test
    void login_unknownOrInactiveAdmin_throws() {
        when(adminUserRepository.findByEmailAndActiveTrue("admin@platform.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adminAuthService.login(new AdminLoginRequest("admin@platform.com", "x")))
                .isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(jwtService);
    }

    @Test
    void login_wrongPassword_throwsAndDoesNotUpdateLastLogin() {
        AdminUser admin = admin();
        when(adminUserRepository.findByEmailAndActiveTrue(admin.getEmail())).thenReturn(Optional.of(admin));
        when(passwordEncoder.matches("wrong", "hash")).thenReturn(false);

        assertThatThrownBy(() -> adminAuthService.login(new AdminLoginRequest(admin.getEmail(), "wrong")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("Invalid password");
        assertThat(admin.getLastLoginAt()).isNull();
        verify(adminUserRepository, never()).save(any());
        verifyNoInteractions(jwtService);
    }

    @Test
    void login_success_updatesLastLoginAndReturnsAdminToken() {
        AdminUser admin = admin();
        when(adminUserRepository.findByEmailAndActiveTrue(admin.getEmail())).thenReturn(Optional.of(admin));
        when(passwordEncoder.matches("secret", "hash")).thenReturn(true);
        when(jwtService.generateAdminToken(admin.getId(), admin.getEmail(), "SUPER_ADMIN", "Ada"))
                .thenReturn("admin-jwt");

        AdminLoginResponse response = adminAuthService.login(new AdminLoginRequest(admin.getEmail(), "secret"));

        assertThat(response.accessToken()).isEqualTo("admin-jwt");
        assertThat(response.refreshToken()).isNotBlank();
        assertThat(response.adminId()).isEqualTo(admin.getId());
        assertThat(response.name()).isEqualTo("Ada");
        assertThat(response.email()).isEqualTo(admin.getEmail());
        assertThat(response.role()).isEqualTo("SUPER_ADMIN");
        assertThat(admin.getLastLoginAt()).isNotNull();
        verify(adminUserRepository).save(admin);
    }

    @Test
    void createAdmin_duplicatedEmail_throws() {
        when(adminUserRepository.existsByEmail("new@platform.com")).thenReturn(true);

        assertThatThrownBy(() -> adminAuthService.createAdmin(
                new CreateAdminRequest("New", "new@platform.com", "password1", null), null))
                .isInstanceOf(ConflictException.class);
        verify(adminUserRepository, never()).save(any());
    }

    @Test
    void createAdmin_defaultsRoleToAdminAndEncodesPassword() {
        UUID creator = UUID.randomUUID();
        when(adminUserRepository.existsByEmail(anyString())).thenReturn(false);
        when(passwordEncoder.encode("password1")).thenReturn("encoded");
        when(adminUserRepository.save(any(AdminUser.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminUser created = adminAuthService.createAdmin(
                new CreateAdminRequest("New", "new@platform.com", "password1", null), creator);

        assertThat(created.getRole()).isEqualTo("ADMIN");
        assertThat(created.getPassword()).isEqualTo("encoded");
        assertThat(created.getCreatedBy()).isEqualTo(creator);
        assertThat(created.getName()).isEqualTo("New");
    }

    @Test
    void createAdmin_keepsExplicitRole() {
        when(adminUserRepository.existsByEmail(anyString())).thenReturn(false);
        when(adminUserRepository.save(any(AdminUser.class))).thenAnswer(inv -> inv.getArgument(0));

        adminAuthService.createAdmin(new CreateAdminRequest("Root", "root@platform.com", "password1", "SUPER_ADMIN"), null);

        ArgumentCaptor<AdminUser> captor = ArgumentCaptor.forClass(AdminUser.class);
        verify(adminUserRepository).save(captor.capture());
        assertThat(captor.getValue().getRole()).isEqualTo("SUPER_ADMIN");
    }

    @Test
    void listAdmins_returnsAll() {
        List<AdminUser> admins = List.of(admin(), admin());
        when(adminUserRepository.findAll()).thenReturn(admins);

        assertThat(adminAuthService.listAdmins()).isEqualTo(admins);
    }
}
