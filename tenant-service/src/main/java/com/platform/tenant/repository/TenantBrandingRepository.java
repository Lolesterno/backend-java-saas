package com.platform.tenant.repository;

import com.platform.tenant.domain.TenantBranding;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TenantBrandingRepository extends JpaRepository<TenantBranding, UUID> {
    Optional<TenantBranding> findByTenantId(UUID tenantId);
}
