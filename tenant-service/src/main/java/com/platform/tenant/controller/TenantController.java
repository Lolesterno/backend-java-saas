package com.platform.tenant.controller;

import com.platform.shared.security.Caller;
import com.platform.tenant.dto.*;
import com.platform.tenant.repository.TenantRepository;
import com.platform.tenant.service.TenantService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/tenants")
@RequiredArgsConstructor
public class TenantController {

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;

    @PostMapping("/create")
    public ResponseEntity<TenantResponse> create(@Valid @RequestBody CreateTenantRequest request) {
        Caller.current().requirePlatformAdmin();
        return ResponseEntity.ok(tenantService.create(request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TenantResponse> getById(@PathVariable UUID id) {
        Caller.current().requireTenantAccess(id);
        return ResponseEntity.ok(tenantService.getById(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<TenantResponse> update(
            @PathVariable UUID id,
            @Valid @RequestBody CreateTenantRequest request
    ) {
        Caller.current().requireTenantManager(id);
        return ResponseEntity.ok(tenantService.update(id, request));
    }

    @GetMapping("/{id}/branding")
    public ResponseEntity<BrandingResponse> getBranding(@PathVariable UUID id) {
        Caller.current().requireTenantAccess(id);
        return  ResponseEntity.ok(tenantService.getBranding(id));
    }

    @PutMapping("/{id}/branding")
    public ResponseEntity<BrandingResponse> updateBranding(
            @PathVariable UUID id,
            @RequestBody BrandingRequest request
            ) {
        Caller.current().requireTenantManager(id);
        return ResponseEntity.ok(tenantService.updateBranding(id, request));
    }

    @GetMapping("/{id}/members")
    public ResponseEntity<List<MemberResponse>> listMembers(@PathVariable UUID id) {
        Caller.current().requireTenantAccess(id);
        return ResponseEntity.ok(tenantService.listMembers(id));
    }

    @PostMapping("/{id}/members")
    public ResponseEntity<MemberResponse> addMember(
            @PathVariable UUID id,
            @Valid @RequestBody InviteMemberRequest request
    ) {
        Caller.current().requireTenantManager(id);
        return ResponseEntity.ok(tenantService.addMember(id, request));
    }

    @DeleteMapping("/{id}/members/{userId}")
    public ResponseEntity<Void> removeMember(
            @PathVariable UUID id,
            @PathVariable UUID userId
    ) {
        Caller.current().requireTenantManager(id);
        tenantService.removeMember(id, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/by-slug/{slug}")
    public ResponseEntity<TenantResponse> getBySlug(@PathVariable String slug) {
        return tenantRepository.findBySlug(slug)
                .map(this::toResponse)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/all")
    public ResponseEntity<List<TenantResponse>> getAll() {
        Caller.current().requirePlatformAdmin();
        return ResponseEntity.ok(tenantService.getAll());
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<Void> toggleStatus(
            @PathVariable UUID id,
            @RequestParam boolean active
    ) {
        Caller.current().requirePlatformAdmin();
        tenantService.toggleStatus(id, active);
        return ResponseEntity.noContent().build();
    }

    private TenantResponse toResponse(com.platform.tenant.domain.Tenant t) {
        return new TenantResponse(t.getId(), t.getName(), t.getSlug(), t.getPlan(), t.isActive(), t.getOwnerId(), t.getCreatedAt());
    }

}
