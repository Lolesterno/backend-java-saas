package com.platform.booking.service;

import com.platform.booking.config.TenantContext;
import com.platform.booking.domain.Booking;
import com.platform.booking.dto.AvailabilityResponse;
import com.platform.booking.repository.BookingRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AvailabilityServiceTest {

    @Mock BookingRepository bookingRepository;
    @InjectMocks AvailabilityService availabilityService;

    private final UUID tenantId = UUID.randomUUID();
    private final UUID vehicleId = UUID.randomUUID();
    private final OffsetDateTime start = OffsetDateTime.of(2026, 12, 1, 10, 0, 0, 0, ZoneOffset.UTC);
    private final OffsetDateTime end = start.plusDays(3);

    @BeforeEach
    void setTenant() {
        TenantContext.setTenantId(tenantId.toString());
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void endBeforeStart_isUnavailable() {
        AvailabilityResponse r = availabilityService.checkAvailability(vehicleId, end, start);

        assertThat(r.available()).isFalse();
        assertThat(r.reason()).contains("End date must be after start date");
        verifyNoInteractions(bookingRepository);
    }

    @Test
    void endEqualsStart_isUnavailable() {
        assertThat(availabilityService.checkAvailability(vehicleId, start, start).available()).isFalse();
    }

    @Test
    void noConflicts_isAvailable() {
        when(bookingRepository.findConflictingBookings(tenantId, vehicleId, start, end)).thenReturn(List.of());

        assertThat(availabilityService.checkAvailability(vehicleId, start, end))
                .isEqualTo(new AvailabilityResponse(vehicleId, true, null, null));
    }

    @Test
    void conflicts_reportCountAndLatestEndAsNextAvailable() {
        Booking b1 = Booking.builder().endDate(start.plusDays(1)).build();
        Booking b2 = Booking.builder().endDate(start.plusDays(5)).build();
        when(bookingRepository.findConflictingBookings(tenantId, vehicleId, start, end)).thenReturn(List.of(b1, b2));

        AvailabilityResponse r = availabilityService.checkAvailability(vehicleId, start, end);

        assertThat(r.available()).isFalse();
        assertThat(r.reason()).isEqualTo("Vehicle has 2 conflicting booking(s)");
        assertThat(r.nextAvailableFrom()).isEqualTo(start.plusDays(5));
    }

    @Test
    void isAvailable_usesGivenTenant() {
        UUID explicitTenant = UUID.randomUUID();
        when(bookingRepository.findConflictingBookings(explicitTenant, vehicleId, start, end))
                .thenReturn(List.of(new Booking()));

        assertThat(availabilityService.isAvailable(explicitTenant, vehicleId, start, end)).isFalse();
        verify(bookingRepository, never()).findConflictingBookings(eq(tenantId), any(), any(), any());
    }

    @Test
    void isAvailable_excludingBooking_ignoresOnlyThatBooking() {
        UUID self = UUID.randomUUID();
        Booking itself = Booking.builder().id(self).build();
        Booking other = Booking.builder().id(UUID.randomUUID()).build();
        when(bookingRepository.findConflictingBookings(tenantId, vehicleId, start, end))
                .thenReturn(List.of(itself))
                .thenReturn(List.of(itself, other));

        assertThat(availabilityService.isAvailable(tenantId, vehicleId, start, end, self)).isTrue();
        assertThat(availabilityService.isAvailable(tenantId, vehicleId, start, end, self)).isFalse();
    }
}
