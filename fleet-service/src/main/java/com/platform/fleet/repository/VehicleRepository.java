package com.platform.fleet.repository;

import com.platform.fleet.domain.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

    List<Vehicle> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId);
    List<Vehicle> findAllByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, String status);
    Optional<Vehicle> findByPlateAndTenantId(String plate, UUID tenantId);
    boolean existsByPlateAndTenantId(String plate, UUID tenantId);

    @Query("SELECT COUNT(v) FROM Vehicle v WHERE v.tenantId = :tenantId")
    long countByTenantId(UUID tenantId);

}
