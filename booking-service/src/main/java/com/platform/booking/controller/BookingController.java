package com.platform.booking.controller;

import com.platform.booking.dto.*;
import com.platform.booking.service.BookingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    @GetMapping("/bookings")
    public ResponseEntity<List<BookingResponse>> list(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(bookingService.list(status));
    }

    @GetMapping("/bookings/{id}")
    public ResponseEntity<BookingResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(bookingService.getById(id));
    }

    @GetMapping("/bookings/vehicle/{vehicleId}")
    public ResponseEntity<List<BookingResponse>> getByVehicle(@PathVariable UUID vehicleId) {
        return ResponseEntity.ok(bookingService.getByVehicle(vehicleId));
    }

    @GetMapping("/bookings/customer/{customerId}")
    public ResponseEntity<List<BookingResponse>> getByCustomer(@PathVariable UUID customerId) {
        return ResponseEntity.ok(bookingService.getByCustomer(customerId));
    }

    @GetMapping("/bookings/calendar")
    public ResponseEntity<List<BookingResponse>> getByDateRange(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        return ResponseEntity.ok(bookingService.getByDateRange(from, to));
    }

    @PostMapping("/bookings")
    public ResponseEntity<BookingResponse> create(
            @Valid @RequestBody CreateBookingRequest request,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return ResponseEntity.ok(bookingService.create(request, userId));
    }

    @PutMapping("/bookings/{id}")
    public ResponseEntity<BookingResponse> update(
            @PathVariable UUID id,
            @RequestBody UpdateBookingRequest request) {
        return ResponseEntity.ok(bookingService.update(id, request));
    }

    @PatchMapping("/bookings/{id}/status")
    public ResponseEntity<BookingResponse> updateStatus(
            @PathVariable UUID id,
            @RequestParam String status) {
        return ResponseEntity.ok(bookingService.updateStatus(id, status));
    }

    @PostMapping("/bookings/availability")
    public ResponseEntity<AvailabilityResponse> checkAvailability(
            @Valid @RequestBody AvailabilityRequest request) {
        return ResponseEntity.ok(bookingService.checkAvailability(request));
    }

    @GetMapping("/bookings/count")
    public ResponseEntity<Long> countActive() {
        return ResponseEntity.ok(bookingService.countActive());
    }
}