package com.platform.auth.controller;

import com.platform.shared.error.UnauthorizedException;

import com.platform.auth.domain.AdminUser;
import com.platform.auth.domain.User;
import com.platform.auth.dto.AdminLoginRequest;
import com.platform.auth.dto.AdminLoginResponse;
import com.platform.auth.dto.CreateAdminRequest;
import com.platform.auth.service.AdminAuthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminAuthController.class)
class AdminAuthControllerTest extends AbstractAuthWebMvcTest {

    @MockBean AdminAuthService adminAuthService;
    @MockBean PasswordEncoder passwordEncoder;

    private static final String NEW_ADMIN_JSON =
            "{\"name\":\"Ada\",\"email\":\"ada@platform.com\",\"password\":\"password1\"}";

    private AdminUser admin(UUID id) {
        return AdminUser.builder().id(id).name("Ada").email("ada@platform.com")
                .role("ADMIN").active(true).password("x").build();
    }

    @Test
    void login_isPublicAndReturnsAdminSession() throws Exception {
        UUID id = UUID.randomUUID();
        when(adminAuthService.login(any())).thenReturn(
                new AdminLoginResponse("jwt", "refresh", id, "Ada", "ada@platform.com", "ADMIN"));

        mockMvc.perform(post("/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AdminLoginRequest("ada@platform.com", "secret"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("jwt"))
                .andExpect(jsonPath("$.adminId").value(id.toString()))
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void login_invalidEmail_returns400() throws Exception {
        mockMvc.perform(post("/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AdminLoginRequest("nope", "secret"))))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(adminAuthService);
    }

    @Test
    @DisplayName("Un SUPER_ADMIN crea admins y createdBy sale de su token, no de una cabecera")
    void createAdmin_bySuperAdmin_usesAuthenticatedAdminAsCreator() throws Exception {
        AdminUser root = platformAdmin("SUPER_ADMIN");
        UUID newId = UUID.randomUUID();
        when(adminAuthService.createAdmin(any(), eq(root.getId()))).thenReturn(admin(newId));

        mockMvc.perform(post("/admin/auth/admins")
                        .with(authenticatedAsPlatformAdmin(root))
                        .header("X-Admin-Id", UUID.randomUUID().toString()) // se ignora
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(NEW_ADMIN_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(newId.toString()))
                .andExpect(jsonPath("$.email").value("ada@platform.com"))
                .andExpect(jsonPath("$.password").doesNotExist());

        verify(adminAuthService).createAdmin(any(CreateAdminRequest.class), eq(root.getId()));
    }

    @Test
    @DisplayName("BUG-SEC-02 corregido: crear admins sin autenticación responde 401")
    void createAdmin_withoutAuthentication_isRejected() throws Exception {
        mockMvc.perform(post("/admin/auth/admins")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CreateAdminRequest("Eve", "eve@evil.com", "password1", "SUPER_ADMIN"))))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(adminAuthService);
    }

    @Test
    void createAdmin_byRegularAdmin_isForbidden() throws Exception {
        mockMvc.perform(post("/admin/auth/admins")
                        .with(authenticatedAsPlatformAdmin(platformAdmin("ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(NEW_ADMIN_JSON))
                .andExpect(status().isForbidden());
        verifyNoInteractions(adminAuthService);
    }

    @Test
    @DisplayName("Un usuario de tenant (aunque tuviera rol SUPER_ADMIN) no es admin de plataforma")
    void createAdmin_byTenantUser_isForbidden() throws Exception {
        User tenantUser = User.builder().id(UUID.randomUUID()).tenantId(UUID.randomUUID())
                .email("owner@acme.com").password("x").role("SUPER_ADMIN").active(true).build();

        mockMvc.perform(post("/admin/auth/admins")
                        .with(authenticatedAs(tenantUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(NEW_ADMIN_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    void createAdmin_shortPassword_returns400() throws Exception {
        mockMvc.perform(post("/admin/auth/admins")
                        .with(authenticatedAsPlatformAdmin(platformAdmin("SUPER_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CreateAdminRequest("Ada", "ada@platform.com", "short", null))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listAdmins_byAnyPlatformAdmin_returnsSummaries() throws Exception {
        when(adminAuthService.listAdmins()).thenReturn(List.of(admin(UUID.randomUUID()), admin(UUID.randomUUID())));

        mockMvc.perform(get("/admin/auth/admins").with(authenticatedAsPlatformAdmin(platformAdmin("ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[0].password").doesNotExist());
    }

    @Test
    void listAdmins_withoutAuthentication_returns401() throws Exception {
        mockMvc.perform(get("/admin/auth/admins")).andExpect(status().isUnauthorized());
    }

    @Test
    void listAdmins_byTenantUser_isForbidden() throws Exception {
        mockMvc.perform(get("/admin/auth/admins").with(authenticatedAs(user(UUID.randomUUID(), UUID.randomUUID()))))
                .andExpect(status().isForbidden());
    }

    // --- BUG-GEN-01: respuestas de error (ProblemDetail) ---

    @Test
    void login_wrongPassword_returns401WithMessage() throws Exception {
        when(adminAuthService.login(any())).thenThrow(new UnauthorizedException("Invalid password credentials"));

        mockMvc.perform(post("/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AdminLoginRequest("ada@platform.com", "wrong"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid password credentials"));
    }
}
