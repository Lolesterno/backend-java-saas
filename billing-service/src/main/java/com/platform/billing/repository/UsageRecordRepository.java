package com.platform.billing.repository;

import com.platform.billing.domain.UsageRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface UsageRecordRepository extends JpaRepository<UsageRecord, UUID> {
    @Query("SELECT SUM(u.quantity) FROM UsageRecord u WHERE u.tenantId = :tenantId AND u.billingPeriod = :billingPeriod AND u.metric = :metric")
    Long sumUsage(@Param("tenantId") UUID tenantId,
                  @Param("billingPeriod") String billingPeriod,
                  @Param("metric") String metric);

    List<UsageRecord> findAllByTenantIdAndBillingPeriodOrderByRecordedAtDesc(UUID tenantId, String billingPeriod);

    @Query("SELECT DISTINCT u.billingPeriod FROM UsageRecord u WHERE u.tenantId = :tenantId ORDER BY u.billingPeriod DESC")
    List<String> findDistinctPeriodsByTenantId(@Param("tenantId") UUID tenantId);
}
