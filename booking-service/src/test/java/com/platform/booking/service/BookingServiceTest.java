package com.platform.booking.service;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.NotFoundException;

import com.platform.booking.config.TenantContext;
import com.platform.booking.domain.Booking;
import com.platform.booking.dto.*;
import com.platform.booking.repository.BookingRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BookingServiceTest {

    @Mock BookingRepository bookingRepository;
    @Mock AvailabilityService availabilityService;
    @Mock StringRedisTemplate redisTemplate;
    @Mock StreamOperations<String, Object, Object> streamOps;

    private BookingService bookingService;
    private final UUID tenantId = UUID.randomUUID();
    private final UUID vehicleId = UUID.randomUUID();
    private final UUID customerId = UUID.randomUUID();
    private final OffsetDateTime start = OffsetDateTime.of(2026, 12, 1, 10, 0, 0, 0, ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        bookingService = new BookingService(bookingRepository, availabilityService, redisTemplate);
        TenantContext.setTenantId(tenantId.toString());
        when(redisTemplate.opsForStream()).thenReturn(streamOps);
        // Simula @PrePersist (id y valores por defecto)
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            if (b.getId() == null) b.setId(UUID.randomUUID());
            if (b.getStatus() == null) b.setStatus("PENDING");
            if (b.getPaymentStatus() == null) b.setPaymentStatus("PENDING");
            return b;
        });
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private Booking booking(String status) {
        return Booking.builder().id(UUID.randomUUID()).tenantId(tenantId).vehicleId(vehicleId).customerId(customerId)
                .status(status).startDate(start).endDate(start.plusDays(3)).rateType("DAILY")
                .rateAmount(new BigDecimal("100")).totalAmount(new BigDecimal("300")).currency("COP")
                .paymentStatus("PENDING").source("DASHBOARD").build();
    }

    private CreateBookingRequest createRequest(OffsetDateTime from, OffsetDateTime to) {
        return new CreateBookingRequest(vehicleId, customerId, from, to, "DAILY", new BigDecimal("100"),
                new BigDecimal("300"), null, null, "Aeropuerto", "Centro", null, null, null);
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> lastEvent() {
        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(streamOps, atLeastOnce()).add(eq("stream:booking:events"), captor.capture());
        return captor.getValue();
    }

    @Nested
    class Create {

        @Test
        void unavailableVehicle_isRejected() {
            when(availabilityService.isAvailable(any(), any(), any(), any())).thenReturn(false);

            assertThatThrownBy(() -> bookingService.create(createRequest(start, start.plusDays(3)), null))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("not available");
            verify(bookingRepository, never()).save(any());
        }

        @Test
        void availableVehicle_createsPendingBookingWithDefaultsAndPublishesEvent() {
            UUID userId = UUID.randomUUID();
            when(availabilityService.isAvailable(tenantId, vehicleId, start, start.plusDays(3))).thenReturn(true);

            BookingResponse response = bookingService.create(createRequest(start, start.plusDays(3)), userId);

            ArgumentCaptor<Booking> captor = ArgumentCaptor.forClass(Booking.class);
            verify(bookingRepository).save(captor.capture());
            Booking saved = captor.getValue();
            assertThat(saved.getTenantId()).isEqualTo(tenantId);
            assertThat(saved.getCurrency()).isEqualTo("COP");
            assertThat(saved.getSource()).isEqualTo("DASHBOARD");
            assertThat(saved.getCreatedBy()).isEqualTo(userId);
            assertThat(response.status()).isEqualTo("PENDING");
            assertThat(response.pickupLocation()).isEqualTo("Aeropuerto");

            assertThat(lastEvent())
                    .containsEntry("eventType", "BOOKING_CREATED")
                    .containsEntry("bookingId", response.id().toString())
                    .containsEntry("vehicleId", vehicleId.toString())
                    .containsEntry("status", "PENDING");
        }

        @Test
        void eventFailure_doesNotBreakCreation() {
            when(availabilityService.isAvailable(any(), any(), any(), any())).thenReturn(true);
            when(streamOps.add(anyString(), any(Map.class))).thenThrow(new RuntimeException("redis down"));

            assertThat(bookingService.create(createRequest(start, start.plusDays(1)), null).id()).isNotNull();
        }

        @Test
        @DisplayName("BUG-BOO-02: create() rechaza endDate anterior a startDate")
        void endBeforeStart_isRejected() {
            when(availabilityService.isAvailable(any(), any(), any(), any())).thenReturn(true);

            assertThatThrownBy(() -> bookingService.create(createRequest(start, start.minusDays(1)), null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class StatusTransitions {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
                "PENDING, CONFIRMED", "PENDING, REJECTED", "PENDING, CANCELLED",
                "CONFIRMED, ACTIVE", "CONFIRMED, CANCELLED",
                "ACTIVE, COMPLETED"})
        void allowedTransitions(String from, String to) {
            Booking b = booking(from);
            when(bookingRepository.findByIdAndTenantId(b.getId(), tenantId)).thenReturn(Optional.of(b));

            BookingResponse response = bookingService.updateStatus(b.getId(), to);

            assertThat(response.status()).isEqualTo(to);
            assertThat(lastEvent()).containsEntry("eventType", "BOOKING_" + to);
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
                "PENDING, ACTIVE", "PENDING, COMPLETED",
                "CONFIRMED, PENDING", "CONFIRMED, COMPLETED",
                "ACTIVE, CANCELLED", "COMPLETED, ACTIVE",
                "CANCELLED, CONFIRMED", "REJECTED, PENDING",
                "UNKNOWN, CONFIRMED"})
        void forbiddenTransitions(String from, String to) {
            Booking b = booking(from);
            when(bookingRepository.findByIdAndTenantId(b.getId(), tenantId)).thenReturn(Optional.of(b));

            assertThatThrownBy(() -> bookingService.updateStatus(b.getId(), to))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Invalid status transition");
            assertThat(b.getStatus()).isEqualTo(from);
            verify(bookingRepository, never()).save(any());
        }

        @Test
        void unknownBooking() {
            when(bookingRepository.findByIdAndTenantId(any(), any())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> bookingService.updateStatus(UUID.randomUUID(), "CONFIRMED"))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessageContaining("Booking not found");
        }
    }

    @Nested
    class Update {

        @ParameterizedTest
        @ValueSource(strings = {"PENDING", "CONFIRMED"})
        void editableStatuses_applyNonNullFields(String status) {
            Booking b = booking(status);
            when(bookingRepository.findByIdAndTenantId(b.getId(), tenantId)).thenReturn(Optional.of(b));

            BookingResponse response = bookingService.update(b.getId(), new UpdateBookingRequest(
                    null, null, "Hotel", null, new BigDecimal("450"), null, "Silla de bebé", null));

            assertThat(response.pickupLocation()).isEqualTo("Hotel");
            assertThat(response.returnLocation()).isEqualTo(b.getReturnLocation());
            assertThat(response.totalAmount()).isEqualByComparingTo("450");
            assertThat(response.notes()).isEqualTo("Silla de bebé");
        }

        @ParameterizedTest
        @ValueSource(strings = {"ACTIVE", "COMPLETED", "CANCELLED", "REJECTED"})
        void nonEditableStatuses_areRejected(String status) {
            Booking b = booking(status);
            when(bookingRepository.findByIdAndTenantId(b.getId(), tenantId)).thenReturn(Optional.of(b));

            assertThatThrownBy(() -> bookingService.update(b.getId(), new UpdateBookingRequest(
                    null, null, "Hotel", null, null, null, null, null)))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Cannot update booking");
        }

        @Test
        @DisplayName("BUG-BOO-01: cambiar las fechas vuelve a comprobar la disponibilidad")
        void changingDates_rechecksAvailability() {
            Booking b = booking("CONFIRMED");
            when(bookingRepository.findByIdAndTenantId(b.getId(), tenantId)).thenReturn(Optional.of(b));
            when(availabilityService.isAvailable(any(), any(), any(), any(), any())).thenReturn(false);

            assertThatThrownBy(() -> bookingService.update(b.getId(), new UpdateBookingRequest(
                    start.plusDays(10), start.plusDays(12), null, null, null, null, null, null)))
                    .isInstanceOf(ConflictException.class);
            assertThat(b.getStartDate()).isEqualTo(start);
        }

        @Test
        void changingDates_whenAvailable_excludesItselfAndApplies() {
            Booking b = booking("PENDING");
            when(bookingRepository.findByIdAndTenantId(b.getId(), tenantId)).thenReturn(Optional.of(b));
            when(availabilityService.isAvailable(tenantId, vehicleId, start.plusDays(1), start.plusDays(4), b.getId()))
                    .thenReturn(true);

            BookingResponse response = bookingService.update(b.getId(), new UpdateBookingRequest(
                    start.plusDays(1), start.plusDays(4), null, null, null, null, null, null));

            assertThat(response.startDate()).isEqualTo(start.plusDays(1));
            assertThat(response.endDate()).isEqualTo(start.plusDays(4));
        }

        @Test
        void changingDates_toInvertedRange_isRejected() {
            Booking b = booking("PENDING");
            when(bookingRepository.findByIdAndTenantId(b.getId(), tenantId)).thenReturn(Optional.of(b));

            assertThatThrownBy(() -> bookingService.update(b.getId(), new UpdateBookingRequest(
                    null, start.minusDays(1), null, null, null, null, null, null)))
                    .isInstanceOf(IllegalArgumentException.class);
            verify(availabilityService, never()).isAvailable(any(), any(), any(), any(), any());
        }
    }

    @Nested
    class Payment {

        @Test
        void paidPendingBooking_isConfirmed() {
            Booking b = booking("PENDING");
            UUID tx = UUID.randomUUID();
            when(bookingRepository.findByIdAndTenantId(b.getId(), tenantId)).thenReturn(Optional.of(b));

            BookingResponse response = bookingService.updatePayment(b.getId(), new UpdatePaymentRequest(tx, "PAID"));

            assertThat(response.status()).isEqualTo("CONFIRMED");
            assertThat(response.paymentStatus()).isEqualTo("PAID");
            assertThat(response.transactionId()).isEqualTo(tx);
            assertThat(lastEvent()).containsEntry("eventType", "BOOKING_CONFIRMED");
        }

        @Test
        void paidConfirmedBooking_keepsStatusWithoutEvent() {
            Booking b = booking("CONFIRMED");
            when(bookingRepository.findByIdAndTenantId(b.getId(), tenantId)).thenReturn(Optional.of(b));

            BookingResponse response = bookingService.updatePayment(b.getId(), new UpdatePaymentRequest(UUID.randomUUID(), "PAID"));

            assertThat(response.status()).isEqualTo("CONFIRMED");
            verifyNoInteractions(streamOps);
        }

        @Test
        void failedPayment_keepsPending() {
            Booking b = booking("PENDING");
            when(bookingRepository.findByIdAndTenantId(b.getId(), tenantId)).thenReturn(Optional.of(b));

            BookingResponse response = bookingService.updatePayment(b.getId(), new UpdatePaymentRequest(UUID.randomUUID(), "FAILED"));

            assertThat(response.status()).isEqualTo("PENDING");
            assertThat(response.paymentStatus()).isEqualTo("FAILED");
        }
    }

    @Nested
    class Queries {

        @Test
        void list_withAndWithoutStatus() {
            when(bookingRepository.findAllByTenantIdOrderByCreatedAtDesc(tenantId)).thenReturn(List.of(booking("PENDING")));
            when(bookingRepository.findAllByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, "ACTIVE")).thenReturn(List.of());

            assertThat(bookingService.list(null)).hasSize(1);
            assertThat(bookingService.list("ACTIVE")).isEmpty();
        }

        @Test
        void byVehicleCustomerAndRange() {
            OffsetDateTime to = start.plusMonths(1);
            when(bookingRepository.findAllByTenantIdAndVehicleIdOrderByStartDateAsc(tenantId, vehicleId)).thenReturn(List.of(booking("PENDING")));
            when(bookingRepository.findAllByTenantIdAndCustomerIdOrderByCreatedAtDesc(tenantId, customerId)).thenReturn(List.of(booking("PENDING")));
            when(bookingRepository.findByDateRange(tenantId, start, to)).thenReturn(List.of(booking("PENDING"), booking("ACTIVE")));

            assertThat(bookingService.getByVehicle(vehicleId)).hasSize(1);
            assertThat(bookingService.getByCustomer(customerId)).hasSize(1);
            assertThat(bookingService.getByDateRange(start, to)).hasSize(2);
        }

        @Test
        void getById_notFound() {
            when(bookingRepository.findByIdAndTenantId(any(), any())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> bookingService.getById(UUID.randomUUID()))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        void countActive_andAvailabilityDelegation() {
            when(bookingRepository.countActiveByTenantId(tenantId)).thenReturn(5L);
            AvailabilityResponse availability = new AvailabilityResponse(vehicleId, true, null, null);
            when(availabilityService.checkAvailability(vehicleId, start, start.plusDays(1))).thenReturn(availability);

            assertThat(bookingService.countActive()).isEqualTo(5L);
            assertThat(bookingService.checkAvailability(new AvailabilityRequest(vehicleId, start, start.plusDays(1))))
                    .isSameAs(availability);
        }
    }
}
