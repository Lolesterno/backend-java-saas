package com.platform.auth.controller;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.UnauthorizedException;
import org.springframework.security.authentication.BadCredentialsException;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import com.platform.auth.domain.User;
import com.platform.auth.dto.*;
import com.platform.auth.service.ApiKeyService;
import com.platform.auth.service.AuthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
class AuthControllerTest extends AbstractAuthWebMvcTest {

    @MockBean
    private AuthService authService;

    @MockBean
    private ApiKeyService apiKeyService;

    @Test
    void register_validRequest_returnsTokens() throws Exception {
        when(authService.register(any())).thenReturn(new AuthResponse("access", "refresh"));

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RegisterRequest("owner@acme.com", "supersecret"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access"))
                .andExpect(jsonPath("$.refreshToken").value("refresh"));

        verify(authService).register(new RegisterRequest("owner@acme.com", "supersecret"));
    }

    @Test
    void register_invalidEmail_returns400() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RegisterRequest("no-es-email", "supersecret"))))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authService);
    }

    @Test
    void register_shortPassword_returns400() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RegisterRequest("owner@acme.com", "1234567"))))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authService);
    }

    @Test
    void login_validRequest_returnsTokens() throws Exception {
        when(authService.login(any())).thenReturn(new AuthResponse("a", "r"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest("owner@acme.com", "x"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("a"));
    }

    @Test
    void login_blankPassword_returns400() throws Exception {
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest("owner@acme.com", ""))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void refresh_blankToken_returns400() throws Exception {
        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshRequest(" "))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void refresh_validToken_returnsNewTokens() throws Exception {
        when(authService.refresh(new RefreshRequest("raw"))).thenReturn(new AuthResponse("a2", "r2"));

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshRequest("raw"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").value("r2"));
    }

    @Test
    @DisplayName("validate extrae el token del header Bearer")
    void validate_stripsBearerPrefix() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(authService.validate("the-token")).thenReturn(new ValidateResponse(true, userId, tenantId, "OWNER", "USER"));

        mockMvc.perform(get("/auth/validate").header("Authorization", "Bearer the-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.tenantId").value(tenantId.toString()))
                .andExpect(jsonPath("$.role").value("OWNER"));
    }

    @Test
    @DisplayName("validate sin prefijo Bearer pasa el header tal cual (usado para API keys)")
    void validate_withoutBearerPrefix_passesRawHeader() throws Exception {
        when(authService.validate("sk_live_abc")).thenReturn(ValidateResponse.invalid());

        mockMvc.perform(get("/auth/validate").header("Authorization", "sk_live_abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false));

        verify(authService).validate("sk_live_abc");
    }

    @Test
    void validate_missingHeader_returns400() throws Exception {
        mockMvc.perform(get("/auth/validate"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void logout_authenticatedUser_revokesSessionAndReturns204() throws Exception {
        UUID userId = UUID.randomUUID();
        User user = user(userId, UUID.randomUUID());

        mockMvc.perform(post("/auth/logout")
                        .header("Authorization", "Bearer tok")
                        .with(authenticatedAs(user)))
                .andExpect(status().isNoContent());

        verify(authService).logout("tok", userId);
    }

    @Test
    @DisplayName("BUG-AUTH-04 corregido: logout sin autenticación responde 401")
    void logout_withoutAuthentication_returns401() throws Exception {
        mockMvc.perform(post("/auth/logout").header("Authorization", "Bearer tok"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validateApiKey_delegatesWithTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        when(apiKeyService.validate("sk_live_abc", tenantId))
                .thenReturn(new ValidateResponse(true, ownerId, tenantId, "API_KEY", "API_KEY"));

        mockMvc.perform(get("/auth/validate-api-key")
                        .header("X-API-Key", "sk_live_abc")
                        .header("X-Tenant-Id", tenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.type").value("API_KEY"))
                .andExpect(jsonPath("$.userId").value(ownerId.toString()));
    }

    @Test
    void validateApiKey_withoutTenant_returns400() throws Exception {
        mockMvc.perform(get("/auth/validate-api-key").header("X-API-Key", "sk_live_abc"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(apiKeyService);
    }

    @Test
    void protectedEndpoint_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/auth/anything-protected"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("BUG-GEN-01 corregido: un email duplicado responde 409 con el mensaje en 'detail'")
    void register_duplicatedEmail_returns409() throws Exception {
        when(authService.register(any())).thenThrow(new ConflictException("Email already registered"));

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RegisterRequest("owner@acme.com", "supersecret"))))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("Email already registered"))
                .andExpect(jsonPath("$.instance").value("/auth/register"));
    }

    // --- BUG-GEN-01: respuestas de error (ProblemDetail) ---

    @Test
    void refresh_invalidToken_returns401() throws Exception {
        when(authService.refresh(any())).thenThrow(new UnauthorizedException("Invalid refresh Token"));

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshRequest("stolen"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid refresh Token"));
    }

    @Test
    @DisplayName("Las excepciones de Spring Security no se convierten en 500: siguen respondiendo 401")
    void login_badCredentials_stillReturns401() throws Exception {
        when(authService.login(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest("owner@acme.com", "wrong"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validationError_listsInvalidFields() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RegisterRequest("no-es-email", "supersecret"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists());
    }

    @Test
    void unexpectedError_returns500WithoutInternals() throws Exception {
        when(authService.login(any())).thenThrow(new RuntimeException("jdbc:postgresql://db:5432 refused"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest("owner@acme.com", "x"))))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Internal server error"));
    }
}
