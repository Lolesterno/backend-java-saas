package com.platform.auth.repository;

import com.platform.auth.domain.AdminUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AdminUserRepository extends JpaRepository<AdminUser, UUID> {
    Optional<AdminUser> findByEmailAndActiveTrue(String email);
    boolean existsByEmail(String email);
    Optional<AdminUser> findByEmailIgnoreCase(String email);
    boolean existsByRoleAndActiveTrue(String role);
}
