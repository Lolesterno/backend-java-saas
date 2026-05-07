package com.platform.payment.repository;

import com.platform.payment.domain.EncryptionKey;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface EncryptionKeyRepository extends JpaRepository<EncryptionKey, UUID> {
    Optional<EncryptionKey> findByTenantIdAndActiveTrue(UUID tenantId);
}
