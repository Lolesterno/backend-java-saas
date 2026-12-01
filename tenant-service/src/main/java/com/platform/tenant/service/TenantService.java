package com.platform.tenant.service;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.NotFoundException;

import com.platform.tenant.domain.Tenant;
import com.platform.tenant.domain.TenantBranding;
import com.platform.tenant.domain.TenantMember;
import com.platform.tenant.dto.*;
import com.platform.tenant.repository.TenantBrandingRepository;
import com.platform.tenant.repository.TenantMemberRepository;
import com.platform.tenant.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TenantService {

    private final TenantRepository tenantRepository;
    private final TenantBrandingRepository brandingRepository;
    private final TenantMemberRepository memberRepository;
    private final StringRedisTemplate redisTemplate;
    private final TenantSchemaService tenantSchemaService;

    @Transactional
    public TenantResponse create(CreateTenantRequest request) {
        if(tenantRepository.existsBySlug(request.slug())) {
            throw new ConflictException("Slug already in use: " + request.slug());
        }

        Tenant tenant = Tenant.builder()
                .name(request.name())
                .slug(request.slug())
                .ownerId(UUID.fromString(request.ownerId()))
                .build();
        tenantRepository.save(tenant);

        TenantBranding branding = TenantBranding.builder()
                .tenantId(tenant.getId())
                .displayName(request.name())
                .build();
        brandingRepository.save(branding);

        TenantMember member = TenantMember.builder()
                .tenantId(tenant.getId())
                .userId(UUID.fromString(request.ownerId()))
                .role("OWNER")
                .joinedAt(OffsetDateTime.now())
                .build();

        memberRepository.save(member);

        redisTemplate.opsForStream().add(
                "stream:tenant:created",
                Map.of(
                        "eventType", "TENANT_CREATED",
                        "tenantId", tenant.getId().toString(),
                        "ownerId", tenant.getOwnerId().toString()
                )
        );

        return toResponse(tenant);
    }

    public TenantResponse getById(UUID id) {
        return tenantRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new NotFoundException("Tenant not found: " + id));
    }

    @Transactional
    public TenantResponse update(UUID id, CreateTenantRequest request) {
        Tenant tenant = tenantRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Tenant not found: " + id));

        tenant.setName(request.name());
        tenantRepository.save(tenant);
        return toResponse(tenant);
    }

    public BrandingResponse getBranding(UUID tenantId) {
        return brandingRepository.findByTenantId(tenantId)
                .map(this::toBrandingResponse)
                .orElseThrow(() -> new NotFoundException("Branding not found for tenant: " + tenantId));
    }

    @Transactional
    public BrandingResponse updateBranding(UUID tenantId, BrandingRequest request) {
        TenantBranding branding = brandingRepository.findByTenantId(tenantId)
                .orElse(TenantBranding.builder().tenantId(tenantId).build());

        if (request.displayName() != null) branding.setDisplayName(request.displayName());
        if (request.logoUrl() != null) branding.setLogoUrl(request.logoUrl());
        if (request.primaryColor() != null) branding.setPrimaryColor(request.primaryColor());
        if (request.secondaryColor() != null) branding.setSecondaryColor(request.secondaryColor());
        if (request.faviconUrl() != null) branding.setFaviconUrl(request.faviconUrl());
        if (request.customDomain() != null) branding.setCustomDomain(request.customDomain());

        brandingRepository.save(branding);
        return toBrandingResponse(branding);
    }

    public List<MemberResponse> listMembers(UUID tenantId) {
        return memberRepository.findAllByTenantIdAndActiveTrue(tenantId)
                .stream().map(this::toMemberResponse).toList();
    }

    @Transactional
    public MemberResponse addMember(UUID tenantId, InviteMemberRequest request) {
        UUID userId = UUID.fromString(request.userId());
        if (memberRepository.existsByTenantIdAndUserId(tenantId, userId)) {
            throw new ConflictException("User is already member of this tenant");
        }

        TenantMember member = TenantMember.builder()
                .tenantId(tenantId)
                .userId(userId)
                .role(request.role() != null ? request.role() : "MEMBER")
                .build();

        memberRepository.save(member);
        return  toMemberResponse(member);
    }

    @Transactional
    public void removeMember(UUID tenantId, UUID userId) {
        TenantMember member = memberRepository.findByTenantIdAndUserId(tenantId, userId)
                .orElseThrow(() -> new NotFoundException("Member not found"));

        member.setActive(false);
        memberRepository.save(member);
    }

    @Transactional
    public TenantResponse createWithId(UUID tenantId, String name, String slug, String ownerId) {
        if (tenantRepository.existsBySlug(slug)) {
            throw new ConflictException("Slug already in use: " + slug);
        }

        Tenant tenant = Tenant.builder()
                .id(tenantId)
                .name(name)
                .slug(slug)
                .ownerId(UUID.fromString(ownerId))
                .build();
        tenantRepository.save(tenant);

        TenantBranding branding = TenantBranding.builder()
                .tenantId(tenant.getId())
                .displayName(name)
                .build();

        brandingRepository.save(branding);

        tenantSchemaService.provisionSchema(tenantId);

        TenantMember owner = TenantMember.builder()
                .tenantId(tenant.getId())
                .userId(UUID.fromString(ownerId))
                .role("OWNER")
                .joinedAt(OffsetDateTime.now())
                .build();

        memberRepository.save(owner);

        redisTemplate.opsForStream().add(
                "stream:tenant:created",
                Map.of(
                        "eventType", "TENANT_CREATED",
                        "tenantId", tenant.getId().toString(),
                        "ownerId", ownerId
                )
        );

        return toResponse(tenant);
    }

    @Transactional
    public void toggleStatus(UUID id, boolean active) {
        tenantRepository.findById(id).ifPresent(t -> {
            t.setActive(active);
            tenantRepository.save(t);
        });
    }

    public List<TenantResponse> getAll() {
        return tenantRepository.findAll()
                .stream().map(this::toResponse).toList();
    }

    private TenantResponse toResponse(Tenant t) {
        return new TenantResponse(t.getId(), t.getName(), t.getSlug(), t.getPlan(), t.isActive(), t.getOwnerId(), t.getCreatedAt());
    }

    private BrandingResponse toBrandingResponse(TenantBranding b) {
        return new BrandingResponse(b.getTenantId(), b.getDisplayName(), b.getLogoUrl(), b.getPrimaryColor(), b.getSecondaryColor(), b.getFaviconUrl(), b.getCustomDomain());
    }

    private MemberResponse toMemberResponse(TenantMember m) {
        return new MemberResponse(m.getId(), m.getUserId(), m.getRole(), m.getInvitedAt(), m.getJoinedAt());
    }

}
