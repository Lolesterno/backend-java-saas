package com.platform.fleet.controller;

import com.platform.shared.error.NotFoundException;
import com.platform.shared.error.ConflictException;

import com.platform.fleet.config.TenantContext;
import com.platform.fleet.dto.*;
import com.platform.fleet.service.FleetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(FleetController.class)
class FleetControllerTest {

    @Autowired MockMvc mockMvc;
    @MockBean FleetService fleetService;

    private final String tenantId = UUID.randomUUID().toString();
    private final UUID vehicleId = UUID.randomUUID();

    private VehicleResponse vehicle() {
        return new VehicleResponse(vehicleId, "CAR", "Mazda", "3", 2022, "ABC123", null, null, 5, "MANUAL",
                "GASOLINE", new BigDecimal("150000"), null, null, null, "AVAILABLE", null, List.of(), List.of(), null);
    }

    private static final String VALID_VEHICLE = """
            {"type":"CAR","brand":"Mazda","model":"3","year":2022,"plate":"ABC123"}
            """;

    @Test
    void list_passesStatusFilterAndTenant() throws Exception {
        AtomicReference<String> seenTenant = new AtomicReference<>();
        when(fleetService.listVehicles("AVAILABLE")).thenAnswer(inv -> {
            seenTenant.set(TenantContext.getTenantId());
            return List.of(vehicle());
        });

        mockMvc.perform(get("/fleet/vehicles").param("status", "AVAILABLE").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].plate").value("ABC123"));

        assertThat(seenTenant.get()).isEqualTo(tenantId);
    }

    @Test
    void getById() throws Exception {
        when(fleetService.getById(vehicleId)).thenReturn(vehicle());

        mockMvc.perform(get("/fleet/vehicles/{id}", vehicleId).header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.brand").value("Mazda"));
    }

    @Test
    void count_isNotConfusedWithId() throws Exception {
        when(fleetService.countVehicles()).thenReturn(3L);

        mockMvc.perform(get("/fleet/vehicles/count").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(content().string("3"));
        verify(fleetService, never()).getById(any());
    }

    @Test
    void create_valid() throws Exception {
        when(fleetService.create(any())).thenReturn(vehicle());

        mockMvc.perform(post("/fleet/vehicles").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_VEHICLE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(vehicleId.toString()));
    }

    @Test
    void create_yearOutOfRange_returns400() throws Exception {
        mockMvc.perform(post("/fleet/vehicles").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_VEHICLE.replace("2022", "1899")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(fleetService);
    }

    @Test
    void create_missingPlate_returns400() throws Exception {
        mockMvc.perform(post("/fleet/vehicles").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"CAR\",\"brand\":\"Mazda\",\"model\":\"3\",\"year\":2022}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void update_statusAndDelete() throws Exception {
        when(fleetService.update(eq(vehicleId), any())).thenReturn(vehicle());

        mockMvc.perform(put("/fleet/vehicles/{id}", vehicleId).header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"color\":\"Azul\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/fleet/vehicles/{id}/status", vehicleId).param("status", "RENTED")
                        .header("X-Tenant-Id", tenantId))
                .andExpect(status().isNoContent());
        verify(fleetService).updateStatus(vehicleId, "RENTED");

        mockMvc.perform(delete("/fleet/vehicles/{id}", vehicleId).header("X-Tenant-Id", tenantId))
                .andExpect(status().isNoContent());
        verify(fleetService).delete(vehicleId);
    }

    @Test
    void pricingEndpoints() throws Exception {
        UUID pricingId = UUID.randomUUID();
        when(fleetService.listPricing(vehicleId)).thenReturn(List.of(new PricingResponse(pricingId, "DAILY", BigDecimal.TEN, "COP")));
        when(fleetService.addPricing(eq(vehicleId), any())).thenReturn(new PricingResponse(pricingId, "DAILY", BigDecimal.TEN, "COP"));

        mockMvc.perform(get("/fleet/vehicles/{id}/pricing", vehicleId).header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].rateType").value("DAILY"));

        mockMvc.perform(post("/fleet/vehicles/{id}/pricing", vehicleId).header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rateType\":\"DAILY\",\"amount\":10}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/fleet/vehicles/{id}/pricing", vehicleId).header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rateType\":\"DAILY\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(delete("/fleet/vehicles/pricing/{id}", pricingId).header("X-Tenant-Id", tenantId))
                .andExpect(status().isNoContent());
        verify(fleetService).removePricing(pricingId);
    }

    @Test
    void seasonEndpoints() throws Exception {
        UUID seasonId = UUID.randomUUID();
        SeasonResponse season = new SeasonResponse(seasonId, "Navidad", LocalDate.of(2026, 12, 15),
                LocalDate.of(2027, 1, 10), new BigDecimal("1.5"), true);
        when(fleetService.listSeasons()).thenReturn(List.of(season));
        when(fleetService.createSeason(any())).thenReturn(season);

        mockMvc.perform(get("/fleet/seasons").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].startDate").value("2026-12-15"));

        mockMvc.perform(post("/fleet/seasons").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Navidad\",\"startDate\":\"2026-12-15\",\"endDate\":\"2027-01-10\",\"multiplier\":1.5}"))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/fleet/seasons/{id}", seasonId).header("X-Tenant-Id", tenantId))
                .andExpect(status().isNoContent());
        verify(fleetService).deleteSeason(seasonId);
    }

    // --- BUG-GEN-01: respuestas de error (ProblemDetail) ---

    @Test
    void unknownVehicle_returns404() throws Exception {
        UUID id = UUID.randomUUID();
        when(fleetService.getById(id)).thenThrow(new NotFoundException("Vehicle not found: " + id));

        mockMvc.perform(get("/fleet/vehicles/{id}", id).header("X-Tenant-Id", tenantId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Vehicle not found: " + id));
    }

    @Test
    void deleteUnknownVehicle_returns404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new NotFoundException("Vehicle not found: " + id)).when(fleetService).delete(id);

        mockMvc.perform(delete("/fleet/vehicles/{id}", id).header("X-Tenant-Id", tenantId))
                .andExpect(status().isNotFound());
    }

    @Test
    void duplicatedPlate_returns409() throws Exception {
        when(fleetService.countVehicles()).thenThrow(new ConflictException("Plate already registered: ABC123"));

        mockMvc.perform(get("/fleet/vehicles/count").header("X-Tenant-Id", tenantId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Plate already registered: ABC123"));
    }
}
