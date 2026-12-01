package com.platform.booking.controller;

import com.platform.shared.error.NotFoundException;
import com.platform.shared.error.ConflictException;

import com.platform.booking.config.TenantContext;
import com.platform.booking.dto.AvailabilityResponse;
import com.platform.booking.dto.BookingResponse;
import com.platform.booking.dto.UpdatePaymentRequest;
import com.platform.booking.service.BookingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BookingController.class)
class BookingControllerTest {

    @Autowired MockMvc mockMvc;
    @MockBean BookingService bookingService;

    private final String tenantId = UUID.randomUUID().toString();
    private final UUID bookingId = UUID.randomUUID();
    private final UUID vehicleId = UUID.randomUUID();
    private final UUID customerId = UUID.randomUUID();

    private static final String VALID_BOOKING = """
            {"vehicleId":"%s","customerId":"%s","startDate":"2026-12-01T10:00:00Z","endDate":"2026-12-04T10:00:00Z",
             "rateType":"DAILY","rateAmount":100,"totalAmount":300}
            """;

    private BookingResponse booking(String status) {
        return new BookingResponse(bookingId, vehicleId, customerId, status,
                OffsetDateTime.of(2026, 12, 1, 10, 0, 0, 0, ZoneOffset.UTC), null, null, null, "DAILY",
                new BigDecimal("100"), new BigDecimal("300"), "COP", BigDecimal.ZERO, null, null, "DASHBOARD",
                "PENDING", null, null);
    }

    @Test
    void list_withTrailingSlash() throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();
        when(bookingService.list("PENDING")).thenAnswer(inv -> {
            seen.set(TenantContext.getTenantId());
            return List.of(booking("PENDING"));
        });

        mockMvc.perform(get("/bookings/").param("status", "PENDING").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        assertThat(seen.get()).isEqualTo(tenantId);
    }

    @Test
    @DisplayName("BUG-BOO-03: GET /bookings sin barra final responde 200")
    void list_withoutTrailingSlash() throws Exception {
        mockMvc.perform(get("/bookings").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("BUG-BOO-03: POST /bookings sin barra final también crea la reserva")
    void create_withoutTrailingSlash() throws Exception {
        when(bookingService.create(any(), isNull())).thenReturn(booking("PENDING"));

        mockMvc.perform(post("/bookings").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BOOKING.formatted(vehicleId, customerId)))
                .andExpect(status().isOk());
    }

    @Test
    void create_valid_passesUserHeader() throws Exception {
        UUID userId = UUID.randomUUID();
        when(bookingService.create(any(), eq(userId))).thenReturn(booking("PENDING"));

        mockMvc.perform(post("/bookings/").header("X-Tenant-Id", tenantId).header("X-User-Id", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BOOKING.formatted(vehicleId, customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(bookingId.toString()));
    }

    @Test
    void create_withoutUserHeader_passesNull() throws Exception {
        when(bookingService.create(any(), isNull())).thenReturn(booking("PENDING"));

        mockMvc.perform(post("/bookings/").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BOOKING.formatted(vehicleId, customerId)))
                .andExpect(status().isOk());
    }

    @Test
    void create_missingRequiredFields_returns400() throws Exception {
        mockMvc.perform(post("/bookings/").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicleId + "\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(bookingService);
    }

    @Test
    void getById_vehicle_customer() throws Exception {
        when(bookingService.getById(bookingId)).thenReturn(booking("PENDING"));
        when(bookingService.getByVehicle(vehicleId)).thenReturn(List.of(booking("PENDING")));
        when(bookingService.getByCustomer(customerId)).thenReturn(List.of());

        mockMvc.perform(get("/bookings/{id}", bookingId).header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
        mockMvc.perform(get("/bookings/vehicle/{id}", vehicleId).header("X-Tenant-Id", tenantId))
                .andExpect(jsonPath("$", hasSize(1)));
        mockMvc.perform(get("/bookings/customer/{id}", customerId).header("X-Tenant-Id", tenantId))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void calendar_parsesIsoDates() throws Exception {
        OffsetDateTime from = OffsetDateTime.of(2026, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime to = OffsetDateTime.of(2026, 12, 31, 23, 59, 0, 0, ZoneOffset.UTC);
        when(bookingService.getByDateRange(from, to)).thenReturn(List.of(booking("CONFIRMED")));

        mockMvc.perform(get("/bookings/calendar")
                        .param("from", "2026-12-01T00:00:00Z").param("to", "2026-12-31T23:59:00Z")
                        .header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("CONFIRMED"));
    }

    @Test
    void calendar_invalidDate_returns400() throws Exception {
        mockMvc.perform(get("/bookings/calendar").param("from", "ayer").param("to", "hoy")
                        .header("X-Tenant-Id", tenantId))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateStatus_update_payment() throws Exception {
        when(bookingService.updateStatus(bookingId, "CONFIRMED")).thenReturn(booking("CONFIRMED"));
        when(bookingService.update(eq(bookingId), any())).thenReturn(booking("PENDING"));
        UUID tx = UUID.randomUUID();
        when(bookingService.updatePayment(bookingId, new UpdatePaymentRequest(tx, "PAID"))).thenReturn(booking("CONFIRMED"));

        mockMvc.perform(patch("/bookings/{id}/status", bookingId).param("status", "CONFIRMED").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        mockMvc.perform(put("/bookings/{id}", bookingId).header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"x\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/bookings/{id}/payment", bookingId).header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transactionId\":\"" + tx + "\",\"paymentStatus\":\"PAID\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    void availability_andCount() throws Exception {
        when(bookingService.checkAvailability(any()))
                .thenReturn(new AvailabilityResponse(vehicleId, false, "Vehicle has 1 conflicting booking(s)", null));
        when(bookingService.countActive()).thenReturn(9L);

        mockMvc.perform(post("/bookings/availability").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicleId + "\",\"startDate\":\"2026-12-01T10:00:00Z\",\"endDate\":\"2026-12-02T10:00:00Z\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));

        mockMvc.perform(get("/bookings/count").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(content().string("9"));
    }

    // --- BUG-GEN-01: respuestas de error (ProblemDetail) ---

    @Test
    void unknownBooking_returns404() throws Exception {
        UUID id = UUID.randomUUID();
        when(bookingService.getById(id)).thenThrow(new NotFoundException("Booking not found: " + id));

        mockMvc.perform(get("/bookings/{id}", id).header("X-Tenant-Id", tenantId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Booking not found: " + id));
    }

    @Test
    void forbiddenStatusTransition_returns409() throws Exception {
        UUID id = UUID.randomUUID();
        when(bookingService.updateStatus(id, "ACTIVE"))
                .thenThrow(new ConflictException("Invalid status transition: COMPLETED → ACTIVE. Allowed: []"));

        mockMvc.perform(patch("/bookings/{id}/status", id).param("status", "ACTIVE").header("X-Tenant-Id", tenantId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Invalid status transition: COMPLETED → ACTIVE. Allowed: []"));
    }

    @Test
    void invalidBookingId_returns400() throws Exception {
        mockMvc.perform(get("/bookings/{id}", "not-a-uuid").header("X-Tenant-Id", tenantId))
                .andExpect(status().isBadRequest());
    }
}
