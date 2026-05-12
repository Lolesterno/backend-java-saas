package com.platform.fleet.repository;

import com.platform.fleet.domain.PricingSeason;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PricingSeasonRepository extends JpaRepository<PricingSeason, UUID> {

    List<PricingSeason> findAllByTenantIdAndActiveTrue(UUID tenantId);

    @Query("SELECT s FROM PricingSeason s WHERE s.tenantId = :tenantId " +
            "AND s.active = true AND :date BETWEEN s.startDate AND s.endDate")
    Optional<PricingSeason> findActiveSeasonForDate(UUID tenantId, LocalDate date);

}
