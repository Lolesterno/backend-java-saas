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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TenantServiceTest {

    @Mock TenantRepository tenantRepository;
    @Mock TenantBrandingRepository brandingRepository;
    @Mock TenantMemberRepository memberRepository;
    @Mock StringRedisTemplate redisTemplate;
    @Mock StreamOperations<String, Object, Object> streamOps;
    @Mock TenantSchemaService tenantSchemaService;

    @InjectMocks TenantService tenantService;

    private final UUID ownerId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForStream()).thenReturn(streamOps);
        // Simula el @PrePersist de Tenant (id autogenerado)
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> {
            Tenant t = inv.getArgument(0);
            if (t.getId() == null) t.setId(UUID.randomUUID());
            return t;
        });
    }

    private Tenant tenant(UUID id) {
        return Tenant.builder().id(id).name("Acme").slug("acme").plan("free").active(true)
                .ownerId(ownerId).createdAt(OffsetDateTime.now()).build();
    }

    @Nested
    class Create {

        @Test
        void duplicatedSlug_isRejected() {
            when(tenantRepository.existsBySlug("acme")).thenReturn(true);

            assertThatThrownBy(() -> tenantService.create(new CreateTenantRequest("Acme", "acme", ownerId.toString())))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Slug already in use");
            verify(tenantRepository, never()).save(any());
        }

        @Test
        void createsTenantBrandingOwnerMembershipAndPublishesEvent() {
            TenantResponse response = tenantService.create(new CreateTenantRequest("Acme", "acme", ownerId.toString()));

            assertThat(response.name()).isEqualTo("Acme");
            assertThat(response.slug()).isEqualTo("acme");
            assertThat(response.ownerId()).isEqualTo(ownerId);

            ArgumentCaptor<TenantBranding> branding = ArgumentCaptor.forClass(TenantBranding.class);
            verify(brandingRepository).save(branding.capture());
            assertThat(branding.getValue().getTenantId()).isEqualTo(response.id());
            assertThat(branding.getValue().getDisplayName()).isEqualTo("Acme");

            ArgumentCaptor<TenantMember> member = ArgumentCaptor.forClass(TenantMember.class);
            verify(memberRepository).save(member.capture());
            assertThat(member.getValue().getRole()).isEqualTo("OWNER");
            assertThat(member.getValue().getUserId()).isEqualTo(ownerId);
            assertThat(member.getValue().getJoinedAt()).isNotNull();

            verify(streamOps).add(eq("stream:tenant:created"), eq(Map.of(
                    "eventType", "TENANT_CREATED",
                    "tenantId", response.id().toString(),
                    "ownerId", ownerId.toString())));
        }

        @Test
        void invalidOwnerId_isRejected() {
            assertThatThrownBy(() -> tenantService.create(new CreateTenantRequest("Acme", "acme", "not-a-uuid")))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("BUG-TEN-03: create() aprovisiona el schema del tenant")
        void provisionsTenantSchema() {
            TenantResponse response = tenantService.create(new CreateTenantRequest("Acme", "acme", ownerId.toString()));

            verify(tenantSchemaService).provisionSchema(response.id());
        }
    }

    @Nested
    class CreateWithId {

        @Test
        void usesGivenIdAndProvisionsSchema() {
            UUID tenantId = UUID.randomUUID();

            TenantResponse response = tenantService.createWithId(tenantId, "john", "john", ownerId.toString());

            assertThat(response.id()).isEqualTo(tenantId);
            verify(tenantSchemaService).provisionSchema(tenantId);
            verify(memberRepository).save(any(TenantMember.class));
            verify(streamOps).add(eq("stream:tenant:created"), any(Map.class));
        }

        @Test
        void duplicatedSlug_isRejectedBeforeProvisioning() {
            when(tenantRepository.existsBySlug("john")).thenReturn(true);

            assertThatThrownBy(() -> tenantService.createWithId(UUID.randomUUID(), "john", "john", ownerId.toString()))
                    .isInstanceOf(ConflictException.class);
            verifyNoInteractions(tenantSchemaService);
        }

        @Test
        void provisioningFailure_propagatesAndNoEventIsPublished() {
            doThrow(new RuntimeException("Schema provisioning failed"))
                    .when(tenantSchemaService).provisionSchema(any());

            assertThatThrownBy(() -> tenantService.createWithId(UUID.randomUUID(), "john", "john", ownerId.toString()))
                    .isInstanceOf(RuntimeException.class);
            verifyNoInteractions(streamOps);
        }
    }

    @Nested
    class Queries {

        @Test
        void getById_found() {
            UUID id = UUID.randomUUID();
            when(tenantRepository.findById(id)).thenReturn(Optional.of(tenant(id)));

            assertThat(tenantService.getById(id).slug()).isEqualTo("acme");
        }

        @Test
        void getById_notFound() {
            UUID id = UUID.randomUUID();
            when(tenantRepository.findById(id)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> tenantService.getById(id))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessageContaining("Tenant not found");
        }

        @Test
        void getAll_mapsEveryTenant() {
            when(tenantRepository.findAll()).thenReturn(List.of(tenant(UUID.randomUUID()), tenant(UUID.randomUUID())));

            assertThat(tenantService.getAll()).hasSize(2);
        }

        @Test
        void update_changesOnlyTheName() {
            UUID id = UUID.randomUUID();
            Tenant t = tenant(id);
            when(tenantRepository.findById(id)).thenReturn(Optional.of(t));

            TenantResponse response = tenantService.update(id, new CreateTenantRequest("Acme 2", "otro-slug", ownerId.toString()));

            assertThat(response.name()).isEqualTo("Acme 2");
            assertThat(response.slug()).isEqualTo("acme");
        }

        @Test
        void update_notFound() {
            when(tenantRepository.findById(any())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> tenantService.update(UUID.randomUUID(),
                    new CreateTenantRequest("x", "xxx", ownerId.toString())))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        void toggleStatus_existingTenant() {
            UUID id = UUID.randomUUID();
            Tenant t = tenant(id);
            when(tenantRepository.findById(id)).thenReturn(Optional.of(t));

            tenantService.toggleStatus(id, false);

            assertThat(t.isActive()).isFalse();
            verify(tenantRepository).save(t);
        }

        @Test
        void toggleStatus_unknownTenant_isNoop() {
            when(tenantRepository.findById(any())).thenReturn(Optional.empty());

            tenantService.toggleStatus(UUID.randomUUID(), false);

            verify(tenantRepository, never()).save(any());
        }
    }

    @Nested
    class Branding {

        @Test
        void getBranding_notFound() {
            when(brandingRepository.findByTenantId(any())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> tenantService.getBranding(UUID.randomUUID()))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        void updateBranding_onlyOverridesNonNullFields() {
            UUID tenantId = UUID.randomUUID();
            TenantBranding existing = TenantBranding.builder().tenantId(tenantId).displayName("Acme")
                    .primaryColor("#111111").secondaryColor("#222222").logoUrl("old.png").build();
            when(brandingRepository.findByTenantId(tenantId)).thenReturn(Optional.of(existing));

            BrandingResponse response = tenantService.updateBranding(tenantId,
                    new BrandingRequest(null, "new.png", "#ff0000", null, null, "rent.acme.com"));

            assertThat(response.displayName()).isEqualTo("Acme");
            assertThat(response.logoUrl()).isEqualTo("new.png");
            assertThat(response.primaryColor()).isEqualTo("#ff0000");
            assertThat(response.secondaryColor()).isEqualTo("#222222");
            assertThat(response.customDomain()).isEqualTo("rent.acme.com");
            verify(brandingRepository).save(existing);
        }

        @Test
        void updateBranding_createsBrandingWhenMissing() {
            UUID tenantId = UUID.randomUUID();
            when(brandingRepository.findByTenantId(tenantId)).thenReturn(Optional.empty());

            BrandingResponse response = tenantService.updateBranding(tenantId,
                    new BrandingRequest("Nuevo", null, null, null, null, null));

            assertThat(response.tenantId()).isEqualTo(tenantId);
            assertThat(response.displayName()).isEqualTo("Nuevo");
        }
    }

    @Nested
    class Members {

        private final UUID tenantId = UUID.randomUUID();
        private final UUID userId = UUID.randomUUID();

        @Test
        void addMember_defaultsToMemberRole() {
            MemberResponse response = tenantService.addMember(tenantId, new InviteMemberRequest(userId.toString(), null));

            assertThat(response.userId()).isEqualTo(userId);
            assertThat(response.role()).isEqualTo("MEMBER");
        }

        @Test
        void addMember_keepsGivenRole() {
            assertThat(tenantService.addMember(tenantId, new InviteMemberRequest(userId.toString(), "ADMIN")).role())
                    .isEqualTo("ADMIN");
        }

        @Test
        void addMember_alreadyMember_isRejected() {
            when(memberRepository.existsByTenantIdAndUserId(tenantId, userId)).thenReturn(true);

            assertThatThrownBy(() -> tenantService.addMember(tenantId, new InviteMemberRequest(userId.toString(), null)))
                    .isInstanceOf(ConflictException.class);
            verify(memberRepository, never()).save(any());
        }

        @Test
        void removeMember_softDeletes() {
            TenantMember member = TenantMember.builder().tenantId(tenantId).userId(userId).active(true).build();
            when(memberRepository.findByTenantIdAndUserId(tenantId, userId)).thenReturn(Optional.of(member));

            tenantService.removeMember(tenantId, userId);

            assertThat(member.isActive()).isFalse();
            verify(memberRepository).save(member);
        }

        @Test
        void removeMember_notFound() {
            when(memberRepository.findByTenantIdAndUserId(tenantId, userId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> tenantService.removeMember(tenantId, userId))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        void listMembers_onlyActive() {
            when(memberRepository.findAllByTenantIdAndActiveTrue(tenantId)).thenReturn(List.of(
                    TenantMember.builder().id(UUID.randomUUID()).userId(userId).role("OWNER").build()));

            assertThat(tenantService.listMembers(tenantId)).extracting(MemberResponse::role).containsExactly("OWNER");
        }
    }
}
