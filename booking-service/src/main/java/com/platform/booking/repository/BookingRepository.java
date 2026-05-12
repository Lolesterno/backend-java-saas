package com.platform.booking.repository;

import com.platform.booking.domain.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    List<Booking> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    List<Booking> findAllByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, String status);

    List<Booking> findAllByTenantIdAndVehicleIdOrderByStartDateAsc(UUID tenantId, UUID vehicleId);

    List<Booking> findAllByTenantIdAndCustomerIdOrderByCreatedAtDesc(UUID tenantId, UUID customerId);

    Optional<Booking> findByIdAndTenantId(UUID id, UUID tenantId);

    @Query("SELECT b FROM Booking b WHERE b.tenantId = :tenantId " +
            "AND b.vehicleId = :vehicleId " +
            "AND b.status NOT IN ('CANCELLED', 'REJECTED') " +
            "AND b.startDate < :endDate AND b.endDate > :startDate")
    List<Booking> findConflictingBookings(UUID tenantId, UUID vehicleId, OffsetDateTime startDate, OffsetDateTime endDate);

    @Query("SELECT COUNT(b) FROM Booking b WHERE b.tenantId = :tenantId " +
            "AND b.status NOT IN ('CANCELLED', 'REJECTED')")
    long countActiveByTenantId(UUID tenantId);

    @Query("SELECT b FROM Booking b WHERE b.tenantId = :tenantId " +
            "AND b.startDate >= :from AND b.startDate <= :to " +
            "ORDER BY b.startDate ASC")
    List<Booking> findByDateRange(UUID tenantId, OffsetDateTime from, OffsetDateTime to);
}
