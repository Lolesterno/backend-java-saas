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

    @GetMapping({"", "/"})
    public ResponseEntity<List<BookingResponse>> list(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(bookingService.list(status));
    }

    @GetMapping("/{id}")
    public ResponseEntity<BookingResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(bookingService.getById(id));
    }

    @GetMapping("/vehicle/{vehicleId}")
    public ResponseEntity<List<BookingResponse>> getByVehicle(@PathVariable UUID vehicleId) {
        return ResponseEntity.ok(bookingService.getByVehicle(vehicleId));
    }

    @GetMapping("/customer/{customerId}")
    public ResponseEntity<List<BookingResponse>> getByCustomer(@PathVariable UUID customerId) {
        return ResponseEntity.ok(bookingService.getByCustomer(customerId));
    }

    @GetMapping("/calendar")
    public ResponseEntity<List<BookingResponse>> getByDateRange(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        return ResponseEntity.ok(bookingService.getByDateRange(from, to));
    }

    @PostMapping({"", "/"})
    public ResponseEntity<BookingResponse> create(
            @Valid @RequestBody CreateBookingRequest request,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return ResponseEntity.ok(bookingService.create(request, userId));
    }

    @PutMapping("/{id}")
    public ResponseEntity<BookingResponse> update(
            @PathVariable UUID id,
            @RequestBody UpdateBookingRequest request) {
        return ResponseEntity.ok(bookingService.update(id, request));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<BookingResponse> updateStatus(
            @PathVariable UUID id,
            @RequestParam String status) {
        return ResponseEntity.ok(bookingService.updateStatus(id, status));
    }

    @PostMapping("/availability")
    public ResponseEntity<AvailabilityResponse> checkAvailability(
            @Valid @RequestBody AvailabilityRequest request) {
        return ResponseEntity.ok(bookingService.checkAvailability(request));
    }

    @PatchMapping("/{id}/payment")
    public ResponseEntity<BookingResponse> updatePayment(
            @PathVariable UUID id,
            @RequestBody UpdatePaymentRequest request
    ) {
        return ResponseEntity.ok(bookingService.updatePayment(id, request));
    }

    @GetMapping("/count")
    public ResponseEntity<Long> countActive() {
        return ResponseEntity.ok(bookingService.countActive());
    }
}