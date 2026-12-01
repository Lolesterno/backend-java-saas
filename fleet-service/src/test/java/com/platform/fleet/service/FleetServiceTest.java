package com.platform.fleet.service;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.NotFoundException;

import com.platform.fleet.config.TenantContext;
import com.platform.fleet.domain.PricingSeason;
import com.platform.fleet.domain.Vehicle;
import com.platform.fleet.domain.VehiclePricing;
import com.platform.fleet.dto.*;
import com.platform.fleet.repository.PricingSeasonRepository;
import com.platform.fleet.repository.VehiclePricingRepository;
import com.platform.fleet.repository.VehicleRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FleetServiceTest {

    @Mock VehicleRepository vehicleRepository;
    @Mock VehiclePricingRepository pricingRepository;
    @Mock PricingSeasonRepository seasonRepository;
    @InjectMocks FleetService fleetService;

    private final UUID tenantId = UUID.randomUUID();
    private final UUID otherTenant = UUID.randomUUID();

    @BeforeEach
    void setTenant() {
        TenantContext.setTenantId(tenantId.toString());
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private Vehicle vehicle(UUID owner) {
        return Vehicle.builder().id(UUID.randomUUID()).tenantId(owner).type("CAR").brand("Mazda").model("3")
                .year(2022).plate("ABC123").status("AVAILABLE").transmission("MANUAL").fuelType("GASOLINE")
                .dailyRate(new BigDecimal("150000")).build();
    }

    private CreateVehicleRequest createRequest(String transmission, String fuelType) {
        return new CreateVehicleRequest("CAR", "Mazda", "3", 2022, "ABC123", "Rojo", "VIN1", 5,
                transmission, fuelType, new BigDecimal("150000"), null, null, null, "Sedán", List.of("a.jpg"), List.of("AC"));
    }

    @Nested
    class Vehicles {

        @Test
        void list_withoutFilter_returnsAllTenantVehicles() {
            when(vehicleRepository.findAllByTenantIdOrderByCreatedAtDesc(tenantId)).thenReturn(List.of(vehicle(tenantId)));

            assertThat(fleetService.listVehicles(null)).hasSize(1);
            verify(vehicleRepository, never()).findAllByTenantIdAndStatusOrderByCreatedAtDesc(any(), any());
        }

        @Test
        void list_withStatusFilter() {
            when(vehicleRepository.findAllByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, "RENTED"))
                    .thenReturn(List.of());

            assertThat(fleetService.listVehicles("RENTED")).isEmpty();
        }

        @Test
        void getById_ownVehicle() {
            Vehicle v = vehicle(tenantId);
            when(vehicleRepository.findById(v.getId())).thenReturn(Optional.of(v));

            VehicleResponse response = fleetService.getById(v.getId());

            assertThat(response.plate()).isEqualTo("ABC123");
            assertThat(response.dailyRate()).isEqualByComparingTo("150000");
        }

        @Test
        @DisplayName("Un vehículo de otro tenant se trata como inexistente (aislamiento)")
        void getById_vehicleOfAnotherTenant_isNotFound() {
            Vehicle v = vehicle(otherTenant);
            when(vehicleRepository.findById(v.getId())).thenReturn(Optional.of(v));

            assertThatThrownBy(() -> fleetService.getById(v.getId()))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessageContaining("Vehicle not found");
        }

        @Test
        void create_duplicatedPlate_isRejected() {
            when(vehicleRepository.existsByPlateAndTenantId("ABC123", tenantId)).thenReturn(true);

            assertThatThrownBy(() -> fleetService.create(createRequest(null, null)))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Plate already registered");
            verify(vehicleRepository, never()).save(any());
        }

        @Test
        void create_appliesDefaultsAndTenant() {
            fleetService.create(createRequest(null, null));

            ArgumentCaptor<Vehicle> captor = ArgumentCaptor.forClass(Vehicle.class);
            verify(vehicleRepository).save(captor.capture());
            Vehicle saved = captor.getValue();
            assertThat(saved.getTenantId()).isEqualTo(tenantId);
            assertThat(saved.getTransmission()).isEqualTo("MANUAL");
            assertThat(saved.getFuelType()).isEqualTo("GASOLINE");
            assertThat(saved.getImages()).containsExactly("a.jpg");
            assertThat(saved.getFeatures()).containsExactly("AC");
        }

        @Test
        void create_keepsExplicitTransmissionAndFuel() {
            VehicleResponse response = fleetService.create(createRequest("AUTOMATIC", "ELECTRIC"));

            assertThat(response.transmission()).isEqualTo("AUTOMATIC");
            assertThat(response.fuelType()).isEqualTo("ELECTRIC");
        }

        @Test
        void update_onlyNonNullFields() {
            Vehicle v = vehicle(tenantId);
            when(vehicleRepository.findById(v.getId())).thenReturn(Optional.of(v));

            VehicleResponse response = fleetService.update(v.getId(), new UpdateVehicleRequest(
                    null, "CX-5", "Azul", null, null, null, new BigDecimal("200000"), null, null, null,
                    "MAINTENANCE", null, null, null));

            assertThat(response.brand()).isEqualTo("Mazda");
            assertThat(response.model()).isEqualTo("CX-5");
            assertThat(response.color()).isEqualTo("Azul");
            assertThat(response.dailyRate()).isEqualByComparingTo("200000");
            assertThat(response.status()).isEqualTo("MAINTENANCE");
            verify(vehicleRepository).save(v);
        }

        @Test
        void update_vehicleOfAnotherTenant_isRejected() {
            Vehicle v = vehicle(otherTenant);
            when(vehicleRepository.findById(v.getId())).thenReturn(Optional.of(v));

            assertThatThrownBy(() -> fleetService.update(v.getId(), new UpdateVehicleRequest(
                    "x", null, null, null, null, null, null, null, null, null, null, null, null, null)))
                    .isInstanceOf(NotFoundException.class);
            assertThat(v.getBrand()).isEqualTo("Mazda");
        }

        @Test
        void updateStatus() {
            Vehicle v = vehicle(tenantId);
            when(vehicleRepository.findById(v.getId())).thenReturn(Optional.of(v));

            fleetService.updateStatus(v.getId(), "RENTED");

            assertThat(v.getStatus()).isEqualTo("RENTED");
        }

        @Test
        void delete_isSoftDelete() {
            Vehicle v = vehicle(tenantId);
            when(vehicleRepository.findById(v.getId())).thenReturn(Optional.of(v));

            fleetService.delete(v.getId());

            assertThat(v.getStatus()).isEqualTo("INACTIVE");
            verify(vehicleRepository).save(v);
            verify(vehicleRepository, never()).delete(any());
        }

        @Test
        void delete_unknownVehicle() {
            when(vehicleRepository.findById(any())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> fleetService.delete(UUID.randomUUID()))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        void count() {
            when(vehicleRepository.countByTenantId(tenantId)).thenReturn(7L);

            assertThat(fleetService.countVehicles()).isEqualTo(7L);
        }

        @Test
        void withoutTenantContext_fails() {
            TenantContext.clear();

            assertThatThrownBy(() -> fleetService.listVehicles(null)).isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    class Pricing {

        @Test
        void addPricing_defaultsToCop() {
            Vehicle v = vehicle(tenantId);
            UUID vehicleId = v.getId();
            when(vehicleRepository.findById(vehicleId)).thenReturn(Optional.of(v));

            PricingResponse response = fleetService.addPricing(vehicleId, new PricingRequest("DAILY", new BigDecimal("100"), null));

            assertThat(response.currency()).isEqualTo("COP");
            ArgumentCaptor<VehiclePricing> captor = ArgumentCaptor.forClass(VehiclePricing.class);
            verify(pricingRepository).save(captor.capture());
            assertThat(captor.getValue().getTenantId()).isEqualTo(tenantId);
            assertThat(captor.getValue().getVehicleId()).isEqualTo(vehicleId);
        }

        @Test
        void listPricing_onlyActive() {
            Vehicle v = vehicle(tenantId);
            UUID vehicleId = v.getId();
            when(vehicleRepository.findById(vehicleId)).thenReturn(Optional.of(v));
            when(pricingRepository.findAllByVehicleIdAndActiveTrue(vehicleId)).thenReturn(List.of(
                    VehiclePricing.builder().rateType("WEEKLY").amount(BigDecimal.TEN).currency("USD").build()));

            assertThat(fleetService.listPricing(vehicleId)).extracting(PricingResponse::rateType).containsExactly("WEEKLY");
        }

        @Test
        void removePricing_softDeletes() {
            VehiclePricing p = VehiclePricing.builder().id(UUID.randomUUID()).tenantId(tenantId).active(true).build();
            when(pricingRepository.findById(p.getId())).thenReturn(Optional.of(p));

            fleetService.removePricing(p.getId());

            assertThat(p.isActive()).isFalse();
        }

        @Test
        void removePricing_unknown_isNoop() {
            when(pricingRepository.findById(any())).thenReturn(Optional.empty());

            fleetService.removePricing(UUID.randomUUID());

            verify(pricingRepository, never()).save(any());
        }

        @Test
        @DisplayName("BUG-FLE-01: no se pueden añadir tarifas a un vehículo de otro tenant")
        void addPricing_onVehicleOfAnotherTenant_isNotFound() {
            Vehicle v = vehicle(otherTenant);
            when(vehicleRepository.findById(v.getId())).thenReturn(Optional.of(v));

            assertThatThrownBy(() -> fleetService.addPricing(v.getId(), new PricingRequest("DAILY", BigDecimal.TEN, null)))
                    .isInstanceOf(NotFoundException.class);
            verify(pricingRepository, never()).save(any());
        }

        @Test
        @DisplayName("BUG-FLE-01: no se pueden listar tarifas de un vehículo de otro tenant")
        void listPricing_ofAnotherTenant_isNotFound() {
            Vehicle v = vehicle(otherTenant);
            when(vehicleRepository.findById(v.getId())).thenReturn(Optional.of(v));

            assertThatThrownBy(() -> fleetService.listPricing(v.getId())).isInstanceOf(NotFoundException.class);
            verifyNoInteractions(pricingRepository);
        }

        @Test
        @DisplayName("BUG-FLE-01: no se pueden desactivar tarifas de otro tenant")
        void removePricing_ofAnotherTenant_isIgnored() {
            VehiclePricing p = VehiclePricing.builder().id(UUID.randomUUID()).tenantId(otherTenant).active(true).build();
            when(pricingRepository.findById(p.getId())).thenReturn(Optional.of(p));

            fleetService.removePricing(p.getId());

            assertThat(p.isActive()).isTrue();
        }
    }

    @Nested
    class Seasons {

        @Test
        void createSeason() {
            SeasonResponse response = fleetService.createSeason(new SeasonRequest("Navidad",
                    LocalDate.of(2026, 12, 15), LocalDate.of(2027, 1, 10), new BigDecimal("1.5")));

            assertThat(response.name()).isEqualTo("Navidad");
            assertThat(response.multiplier()).isEqualByComparingTo("1.5");
            ArgumentCaptor<PricingSeason> captor = ArgumentCaptor.forClass(PricingSeason.class);
            verify(seasonRepository).save(captor.capture());
            assertThat(captor.getValue().getTenantId()).isEqualTo(tenantId);
        }

        @Test
        void listSeasons() {
            when(seasonRepository.findAllByTenantIdAndActiveTrue(tenantId)).thenReturn(List.of(
                    PricingSeason.builder().name("Semana Santa").active(true).build()));

            assertThat(fleetService.listSeasons()).extracting(SeasonResponse::name).containsExactly("Semana Santa");
        }

        @Test
        void deleteSeason_softDeletes() {
            PricingSeason s = PricingSeason.builder().id(UUID.randomUUID()).tenantId(tenantId).active(true).build();
            when(seasonRepository.findById(s.getId())).thenReturn(Optional.of(s));

            fleetService.deleteSeason(s.getId());

            assertThat(s.isActive()).isFalse();
        }

        @Test
        @DisplayName("BUG-FLE-01: no se pueden desactivar temporadas de otro tenant")
        void deleteSeason_ofAnotherTenant_isIgnored() {
            PricingSeason s = PricingSeason.builder().id(UUID.randomUUID()).tenantId(otherTenant).active(true).build();
            when(seasonRepository.findById(s.getId())).thenReturn(Optional.of(s));

            fleetService.deleteSeason(s.getId());

            assertThat(s.isActive()).isTrue();
            verify(seasonRepository, never()).save(any());
        }

        @Test
        void createSeason_nonPositiveMultiplier_isRejected() {
            assertThatThrownBy(() -> fleetService.createSeason(new SeasonRequest("Gratis",
                    LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 20), BigDecimal.ZERO)))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("BUG-FLE-02: una temporada con endDate < startDate se rechaza")
        void createSeason_endBeforeStart_isRejected() {
            assertThatThrownBy(() -> fleetService.createSeason(new SeasonRequest("Mal",
                    LocalDate.of(2027, 1, 10), LocalDate.of(2026, 12, 15), BigDecimal.ONE)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
