package com.platform.booking.service;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.NotFoundException;

import com.platform.booking.config.TenantContext;
import com.platform.booking.domain.Booking;
import com.platform.booking.dto.*;
import com.platform.booking.repository.BookingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingService {

    private final BookingRepository bookingRepository;
    private final AvailabilityService availabilityService;
    private final StringRedisTemplate redisTemplate;

    public List<BookingResponse> list(String status) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        List<Booking> bookings = status != null
                ? bookingRepository.findAllByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, status)
                : bookingRepository.findAllByTenantIdOrderByCreatedAtDesc(tenantId);
        return bookings.stream().map(this::toResponse).toList();
    }

    public BookingResponse getById(UUID id) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return bookingRepository.findByIdAndTenantId(id, tenantId)
                .map(this::toResponse)
                .orElseThrow(() -> new NotFoundException("Booking not found: " + id));
    }

    public List<BookingResponse> getByVehicle(UUID vehicleId) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return bookingRepository
                .findAllByTenantIdAndVehicleIdOrderByStartDateAsc(tenantId, vehicleId)
                .stream().map(this::toResponse).toList();
    }

    public List<BookingResponse> getByCustomer(UUID customerId) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return bookingRepository
                .findAllByTenantIdAndCustomerIdOrderByCreatedAtDesc(tenantId, customerId)
                .stream().map(this::toResponse).toList();
    }

    public List<BookingResponse> getByDateRange(OffsetDateTime from, OffsetDateTime to) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return bookingRepository.findByDateRange(tenantId, from, to)
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public BookingResponse create(CreateBookingRequest request, UUID createdBy) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        requireValidRange(request.startDate(), request.endDate()); // BUG-BOO-02

        if (!availabilityService.isAvailable(tenantId, request.vehicleId(),
                request.startDate(), request.endDate())) {
            throw new ConflictException("Vehicle is not available for the requested dates");
        }

        Booking booking = Booking.builder()
                .tenantId(tenantId)
                .vehicleId(request.vehicleId())
                .customerId(request.customerId())
                .startDate(request.startDate())
                .endDate(request.endDate())
                .rateType(request.rateType())
                .rateAmount(request.rateAmount())
                .totalAmount(request.totalAmount())
                .currency(request.currency() != null ? request.currency() : "COP")
                .depositAmount(request.depositAmount())
                .pickupLocation(request.pickupLocation())
                .returnLocation(request.returnLocation())
                .notes(request.notes())
                .internalNotes(request.internalNotes())
                .source(request.source() != null ? request.source() : "DASHBOARD")
                .createdBy(createdBy)
                .build();

        bookingRepository.save(booking);
        log.info("Booking created: {} - Vehicle: {} - Customer: {} - Tenant: {}",
                booking.getId(), booking.getVehicleId(), booking.getCustomerId(), tenantId);

        publishEvent("BOOKING_CREATED", booking);
        return toResponse(booking);
    }

    @Transactional
    public BookingResponse update(UUID id, UpdateBookingRequest request) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        Booking booking = bookingRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Booking not found: " + id));

        if (!List.of("PENDING", "CONFIRMED").contains(booking.getStatus())) {
            throw new ConflictException("Cannot update booking in status: " + booking.getStatus());
        }

        OffsetDateTime newStart = request.startDate() != null ? request.startDate() : booking.getStartDate();
        OffsetDateTime newEnd = request.endDate() != null ? request.endDate() : booking.getEndDate();
        boolean datesChanged = !newStart.isEqual(booking.getStartDate()) || !newEnd.isEqual(booking.getEndDate());
        if (datesChanged) {
            // BUG-BOO-01: al mover las fechas hay que volver a comprobar solapes (sin contar esta reserva)
            requireValidRange(newStart, newEnd);
            if (!availabilityService.isAvailable(tenantId, booking.getVehicleId(), newStart, newEnd, booking.getId())) {
                throw new ConflictException("Vehicle is not available for the requested dates");
            }
            booking.setStartDate(newStart);
            booking.setEndDate(newEnd);
        }
        if (request.pickupLocation() != null) booking.setPickupLocation(request.pickupLocation());
        if (request.returnLocation() != null) booking.setReturnLocation(request.returnLocation());
        if (request.totalAmount() != null) booking.setTotalAmount(request.totalAmount());
        if (request.depositAmount() != null) booking.setDepositAmount(request.depositAmount());
        if (request.notes() != null) booking.setNotes(request.notes());
        if (request.internalNotes() != null) booking.setInternalNotes(request.internalNotes());

        bookingRepository.save(booking);
        return toResponse(booking);
    }

    private static void requireValidRange(OffsetDateTime start, OffsetDateTime end) {
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("End date must be after start date");
        }
    }

    @Transactional
    public BookingResponse updateStatus(UUID id, String newStatus) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        Booking booking = bookingRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Booking not found: " + id));

        validateStatusTransition(booking.getStatus(), newStatus);
        booking.setStatus(newStatus);
        bookingRepository.save(booking);

        log.info("Booking {} status: {} → {}", id, booking.getStatus(), newStatus);
        publishEvent("BOOKING_" + newStatus, booking);
        return toResponse(booking);
    }

    @Transactional
    public BookingResponse updatePayment(UUID id, UpdatePaymentRequest request) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        Booking booking = bookingRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Booking not found: " + id));

        booking.setTransactionId(request.transactionId());
        booking.setPaymentStatus(request.paymentStatus());

        if ("PAID".equals(request.paymentStatus()) && "PENDING".equals(booking.getStatus())) {
            booking.setStatus("CONFIRMED");
            publishEvent("BOOKING_CONFIRMED", booking);
        }

        bookingRepository.save(booking);
        log.info("Booking {} payment updated: {} - tx: {}", id, request.paymentStatus(), request.transactionId());
        return toResponse(booking);
    }

    public AvailabilityResponse checkAvailability(AvailabilityRequest request) {
        return availabilityService.checkAvailability(
                request.vehicleId(), request.startDate(), request.endDate());
    }

    public long countActive() {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return bookingRepository.countActiveByTenantId(tenantId);
    }

    private void validateStatusTransition(String current, String next) {
        Map<String, List<String>> allowed = Map.of(
                "PENDING",   List.of("CONFIRMED", "REJECTED", "CANCELLED"),
                "CONFIRMED", List.of("ACTIVE", "CANCELLED"),
                "ACTIVE",    List.of("COMPLETED"),
                "COMPLETED", List.of(),
                "CANCELLED", List.of(),
                "REJECTED",  List.of()
        );

        List<String> validNext = allowed.getOrDefault(current, List.of());
        if (!validNext.contains(next)) {
            throw new ConflictException(
                    "Invalid status transition: " + current + " → " + next +
                            ". Allowed: " + validNext
            );
        }
    }

    private void publishEvent(String eventType, Booking booking) {
        try {
            redisTemplate.opsForStream().add(
                    "stream:booking:events",
                    Map.of(
                            "eventType", eventType,
                            "bookingId", booking.getId().toString(),
                            "tenantId", booking.getTenantId().toString(),
                            "vehicleId", booking.getVehicleId().toString(),
                            "customerId", booking.getCustomerId().toString(),
                            "status", booking.getStatus()
                    )
            );
        } catch (Exception e) {
            log.error("Failed to publish booking event: {}", e.getMessage());
        }
    }

    private BookingResponse toResponse(Booking b) {
        return new BookingResponse(
                b.getId(), b.getVehicleId(), b.getCustomerId(),
                b.getStatus(), b.getStartDate(), b.getEndDate(),
                b.getPickupLocation(), b.getReturnLocation(),
                b.getRateType(), b.getRateAmount(), b.getTotalAmount(),
                b.getCurrency(), b.getDepositAmount(), b.getNotes(),
                b.getInternalNotes(), b.getSource(), b.getPaymentStatus(),
                b.getTransactionId(), b.getCreatedAt()
        );
    }
}