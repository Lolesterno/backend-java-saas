package com.platform.customer.repository;

import com.platform.customer.domain.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    List<Customer> findAllByTenantIdAndActiveTrueOrderByCreatedAtDesc(UUID tenantId);

    Optional<Customer> findByIdAndTenantId(UUID id, UUID tenantId);

    boolean existsByEmailAndTenantId(String email, UUID tenantId);

    boolean existsByDocumentNumberAndTenantId(String documentNumber, UUID tenantID);

    @Query("SELECT c FROM Customer c WHERE c.tenantId = :tenantId AND c.active = true " +
            "AND (LOWER(c.firstName) LIKE LOWER(CONCAT('%', :query, '%')) " +
            "OR LOWER(c.lastName) LIKE LOWER(CONCAT('%', :query, '%')) " +
            "OR LOWER(c.email) LIKE LOWER(CONCAT('%', :query, '%')) " +
            "OR c.documentNumber LIKE CONCAT('%', :query, '%'))")
    List<Customer> search(UUID tenantId, String query);

    @Query("SELECT COUNT(c) FROM Customer c WHERE c.tenantId = :tenantId AND c.active = true")
    long countByTenantId(UUID tenantId);
}
