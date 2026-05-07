package com.platform.payment.repository;

import com.platform.payment.domain.CardVault;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CardVaultRepository extends JpaRepository<CardVault, UUID> {

    Optional<CardVault> findByTokenAndActiveTrue(String token);
    Optional<CardVault> findByCardHashAndTenantId(String cardHash, UUID tenantId);

}
