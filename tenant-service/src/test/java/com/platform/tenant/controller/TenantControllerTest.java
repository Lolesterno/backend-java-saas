package com.platform.tenant.controller;

import com.platform.shared.error.NotFoundException;
import com.platform.shared.error.ConflictException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.platform.tenant.config.SecurityConfig;
import com.platform.tenant.domain.Tenant;
import com.platform.tenant.dto.*;
import com.platform.tenant.repository.TenantRepository;
import com.platform.tenant.service.TenantService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TenantController.class)
@Import(SecurityConfig.class)
class TenantControllerTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    @MockBean TenantService tenantService;
    @MockBean TenantRepository tenantRepository;

    private final UUID id = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();

    private TenantResponse response() {
        return new TenantResponse(id, "Acme", "acme", "free", true, ownerId, OffsetDateTime.now());
    }

    @Test
    void create_valid_returnsTenant() throws Exception {
        when(tenantService.create(any())).thenReturn(response());

        mockMvc.perform(post("/tenants/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTenantRequest("Acme", "acme", ownerId.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.slug").value("acme"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"AC", "Acme", "acme corp", "acme_corp", "acme!"})
    void create_invalidSlug_returns400(String slug) throws Exception {
        mockMvc.perform(post("/tenants/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTenantRequest("Acme", slug, ownerId.toString()))))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(tenantService);
    }

    @Test
    void getById_returnsTenant() throws Exception {
        when(tenantService.getById(id)).thenReturn(response());

        mockMvc.perform(get("/tenants/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Acme"));
    }

    @Test
    void update_delegatesToService() throws Exception {
        when(tenantService.update(eq(id), any())).thenReturn(response());

        mockMvc.perform(put("/tenants/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTenantRequest("Acme", "acme", ownerId.toString()))))
                .andExpect(status().isOk());
    }

    @Test
    void bySlug_found() throws Exception {
        Tenant tenant = Tenant.builder().id(id).name("Acme").slug("acme").plan("pro").active(true).ownerId(ownerId).build();
        when(tenantRepository.findBySlug("acme")).thenReturn(Optional.of(tenant));

        mockMvc.perform(get("/tenants/by-slug/acme"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.plan").value("pro"));
    }

    @Test
    void bySlug_notFound_returns404() throws Exception {
        when(tenantRepository.findBySlug("ghost")).thenReturn(Optional.empty());

        mockMvc.perform(get("/tenants/by-slug/ghost"))
                .andExpect(status().isNotFound());
    }

    @Test
    void all_listsTenants() throws Exception {
        when(tenantService.getAll()).thenReturn(List.of(response(), response()));

        mockMvc.perform(get("/tenants/all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void toggleStatus_returns204() throws Exception {
        mockMvc.perform(patch("/tenants/{id}/status", id).param("active", "false"))
                .andExpect(status().isNoContent());

        verify(tenantService).toggleStatus(id, false);
    }

    @Test
    void branding_getAndUpdate() throws Exception {
        BrandingResponse branding = new BrandingResponse(id, "Acme", null, "#6366f1", "#8b5cf6", null, null);
        when(tenantService.getBranding(id)).thenReturn(branding);
        when(tenantService.updateBranding(eq(id), any())).thenReturn(branding);

        mockMvc.perform(get("/tenants/{id}/branding", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.primaryColor").value("#6366f1"));

        mockMvc.perform(put("/tenants/{id}/branding", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Acme\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void members_listAddRemove() throws Exception {
        UUID userId = UUID.randomUUID();
        MemberResponse member = new MemberResponse(UUID.randomUUID(), userId, "MEMBER", null, null);
        when(tenantService.listMembers(id)).thenReturn(List.of(member));
        when(tenantService.addMember(eq(id), any())).thenReturn(member);

        mockMvc.perform(get("/tenants/{id}/members", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].role").value("MEMBER"));

        mockMvc.perform(post("/tenants/{id}/members", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteMemberRequest(userId.toString(), null))))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/tenants/{id}/members/{userId}", id, userId))
                .andExpect(status().isNoContent());
        verify(tenantService).removeMember(id, userId);
    }

    @Test
    void addMember_blankUserId_returns400() throws Exception {
        mockMvc.perform(post("/tenants/{id}/members", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    // --- BUG-GEN-01: respuestas de error (ProblemDetail) ---

    @Test
    void unknownTenant_returns404() throws Exception {
        UUID id = UUID.randomUUID();
        when(tenantService.getById(id)).thenThrow(new NotFoundException("Tenant not found: " + id));

        mockMvc.perform(get("/tenants/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Tenant not found: " + id));
    }

    @Test
    void removeUnknownMember_returns404() throws Exception {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        doThrow(new NotFoundException("Member not found")).when(tenantService).removeMember(id, userId);

        mockMvc.perform(delete("/tenants/{id}/members/{userId}", id, userId))
                .andExpect(status().isNotFound());
    }

    @Test
    void duplicatedSlug_returns409() throws Exception {
        UUID id = UUID.randomUUID();
        when(tenantService.getBranding(id)).thenThrow(new ConflictException("Slug already in use: acme"));

        mockMvc.perform(get("/tenants/{id}/branding", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Slug already in use: acme"));
    }
}
