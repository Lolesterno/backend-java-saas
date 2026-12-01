package com.platform.auth.controller;

import com.platform.auth.domain.User;
import com.platform.auth.dto.ApiKeyResponse;
import com.platform.auth.service.ApiKeyService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ApiKeyController.class)
class ApiKeyControllerTest extends AbstractAuthWebMvcTest {

    @MockBean ApiKeyService apiKeyService;

    private final UUID tenantId = UUID.randomUUID();
    private final User owner = user(UUID.randomUUID(), tenantId);

    @Test
    void create_defaultsToLiveEnvironment() throws Exception {
        UUID keyId = UUID.randomUUID();
        when(apiKeyService.create(any(User.class), eq("web"), eq("live")))
                .thenReturn(new ApiKeyResponse(keyId, "web", "live", "sk_live_xxx", null));

        mockMvc.perform(post("/auth/apikeys/create").param("name", "web").with(authenticatedAs(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(keyId.toString()))
                .andExpect(jsonPath("$.key").value("sk_live_xxx"));

        verify(apiKeyService).create(owner, "web", "live");
    }

    @Test
    void create_sandboxEnvironment() throws Exception {
        when(apiKeyService.create(any(User.class), eq("qa"), eq("sandbox")))
                .thenReturn(new ApiKeyResponse(UUID.randomUUID(), "qa", "sandbox", "sk_sandbox_x", null));

        mockMvc.perform(post("/auth/apikeys/create")
                        .param("name", "qa").param("environment", "sandbox")
                        .with(authenticatedAs(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.environment").value("sandbox"));
    }

    @Test
    void create_missingName_returns400() throws Exception {
        mockMvc.perform(post("/auth/apikeys/create").with(authenticatedAs(owner)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(apiKeyService);
    }

    @Test
    void list_usesTenantOfAuthenticatedUser() throws Exception {
        when(apiKeyService.list(tenantId)).thenReturn(List.of(
                new ApiKeyResponse(UUID.randomUUID(), "web", "live", null, null)));

        mockMvc.perform(get("/auth/apikeys/list").with(authenticatedAs(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("web"));
    }

    @Test
    void revoke_returns204() throws Exception {
        UUID keyId = UUID.randomUUID();

        mockMvc.perform(delete("/auth/apikeys/{id}", keyId).with(authenticatedAs(owner)))
                .andExpect(status().isNoContent());

        verify(apiKeyService).revoke(keyId, tenantId);
    }

    @Test
    void revoke_invalidUuid_returns400() throws Exception {
        mockMvc.perform(delete("/auth/apikeys/{id}", "not-a-uuid").with(authenticatedAs(owner)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void list_withoutAuthentication_returns401() throws Exception {
        mockMvc.perform(get("/auth/apikeys/list")).andExpect(status().isUnauthorized());
        verifyNoInteractions(apiKeyService);
    }
}
