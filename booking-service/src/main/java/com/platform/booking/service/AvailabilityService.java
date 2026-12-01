package com.platform.booking.service;

import com.platform.booking.config.TenantContext;
import com.platform.booking.domain.Booking;
import com.platform.booking.dto.AvailabilityResponse;
import com.platform.booking.repository.BookingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AvailabilityService {

    private final BookingRepository bookingRepository;

    public AvailabilityResponse checkAvailability(UUID vehicleId, OffsetDateTime startDate, OffsetDateTime endDate){
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());

        if (endDate.isBefore(startDate) || endDate.isEqual(startDate)) {
            return new AvailabilityResponse(vehicleId, false, "End date must be after start date", null);
        }

        List<Booking> conflicts = bookingRepository
                .findConflictingBookings(tenantId, vehicleId, startDate, endDate);

        if (conflicts.isEmpty()) {
            return new AvailabilityResponse(vehicleId, true, null, null);
        }

        OffsetDateTime nextAvailable = conflicts.stream()
                .map(Booking::getEndDate)
                .max(Comparator.naturalOrder())
                .orElse(null);

        return new AvailabilityResponse(vehicleId, false, "Vehicle has " + conflicts.size() + " conflicting booking(s)", nextAvailable);
    }

    public boolean isAvailable(UUID tenantId, UUID vehicleId, OffsetDateTime startDate, OffsetDateTime endDate) {
        return bookingRepository.findConflictingBookings(tenantId, vehicleId, startDate, endDate)
                .isEmpty();
    }

    /** Igual que {@link #isAvailable(UUID, UUID, OffsetDateTime, OffsetDateTime)} pero ignorando una reserva (la que se edita). */
    public boolean isAvailable(UUID tenantId, UUID vehicleId, OffsetDateTime startDate, OffsetDateTime endDate,
                               UUID excludedBookingId) {
        return bookingRepository.findConflictingBookings(tenantId, vehicleId, startDate, endDate)
                .stream()
                .allMatch(b -> b.getId() != null && b.getId().equals(excludedBookingId));
    }
}
