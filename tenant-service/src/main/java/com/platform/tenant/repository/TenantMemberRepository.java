package com.platform.tenant.repository;

import com.platform.tenant.domain.TenantMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantMemberRepository extends JpaRepository<TenantMember, UUID> {
    List<TenantMember> findAllByTenantIdAndActiveTrue(UUID tenantId);
    Optional<TenantMember> findByTenantIdAndUserId(UUID tenantId, UUID userId);
    boolean existsByTenantIdAndUserId(UUID tenantId, UUID userId);
}
