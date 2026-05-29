package com.platform.billing.repository;

import com.platform.billing.domain.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {
    Optional<Subscription> findByTenantId(UUID tenantId);
    Optional<Subscription> findByTenantIdAndStatus(UUID tenantId, String status);
}
