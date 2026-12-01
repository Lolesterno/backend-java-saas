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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FleetService {

    private final VehicleRepository vehicleRepository;
    private final VehiclePricingRepository pricingRepository;
    private final PricingSeasonRepository seasonRepository;

    public List<VehicleResponse> listVehicles(String statusFilter) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());

        List<Vehicle> vehicles = statusFilter != null
                ? vehicleRepository.findAllByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, statusFilter)
                : vehicleRepository.findAllByTenantIdOrderByCreatedAtDesc(tenantId);

        return vehicles.stream().map(this::toResponse).toList();
    }

    public VehicleResponse getById(UUID id) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return vehicleRepository.findById(id)
                .filter(v -> v.getTenantId().equals(tenantId))
                .map(this::toResponse)
                .orElseThrow(() -> new NotFoundException("Vehicle not found: " + id));
    }

    @Transactional
    public VehicleResponse create(CreateVehicleRequest request) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());

        if (vehicleRepository.existsByPlateAndTenantId(request.plate(), tenantId)) {
            throw new ConflictException("Plate already registered: " + request.plate());
        }

        Vehicle vehicle = Vehicle.builder()
                .tenantId(tenantId)
                .type(request.type())
                .brand(request.brand())
                .model(request.model())
                .year(request.year())
                .plate(request.plate())
                .color(request.color())
                .vin(request.vin())
                .seats(request.seats())
                .transmission(request.transmission() != null ? request.transmission() : "MANUAL")
                .fuelType(request.fuelType() != null ? request.fuelType() : "GASOLINE")
                .dailyRate(request.dailyRate())
                .hourlyRate(request.hourlyRate())
                .weeklyRate(request.weeklyRate())
                .monthlyRate(request.monthlyRate())
                .description(request.description())
                .images(request.images())
                .features(request.features())
                .build();

        vehicleRepository.save(vehicle);
        log.info("Vehicle created: {} {} {} - Tenant: {}", vehicle.getBrand(), vehicle.getModel(), vehicle.getPlate(), tenantId);
        return toResponse(vehicle);
    }

    @Transactional
    public VehicleResponse update(UUID id, UpdateVehicleRequest request) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());

        Vehicle vehicle = vehicleRepository.findById(id)
                .filter(v -> v.getTenantId().equals(tenantId))
                .orElseThrow(() -> new NotFoundException("Vehicle not found: " + id));

        if (request.brand() != null) vehicle.setBrand(request.brand());
        if (request.model() != null) vehicle.setModel(request.model());
        if (request.color() != null) vehicle.setColor(request.color());
        if (request.seats() != null) vehicle.setSeats(request.seats());
        if (request.transmission() != null) vehicle.setTransmission(request.transmission());
        if (request.fuelType() != null) vehicle.setFuelType(request.fuelType());
        if (request.dailyRate() != null) vehicle.setDailyRate(request.dailyRate());
        if (request.hourlyRate() != null) vehicle.setHourlyRate(request.hourlyRate());
        if (request.weeklyRate() != null) vehicle.setWeeklyRate(request.weeklyRate());
        if (request.monthlyRate() != null) vehicle.setMonthlyRate(request.monthlyRate());
        if (request.status() != null) vehicle.setStatus(request.status());
        if (request.description() != null) vehicle.setDescription(request.description());
        if (request.images() != null) vehicle.setImages(request.images());
        if (request.features() != null) vehicle.setFeatures(request.features());

        vehicleRepository.save(vehicle);
        return toResponse(vehicle);
    }

    @Transactional
    public  void updateStatus(UUID id, String status) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        Vehicle vehicle =vehicleRepository.findById(id)
                .filter(v -> v.getTenantId().equals(tenantId))
                .orElseThrow(() -> new NotFoundException("Vehicle not found: " + id));

        vehicle.setStatus(status);
        vehicleRepository.save(vehicle);
        log.info("Vehicle {} status updated to {}", id, status);
    }

    @Transactional
    public void delete(UUID id) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        Vehicle vehicle = vehicleRepository.findById(id)
                .filter(v -> v.getTenantId().equals(tenantId))
                .orElseThrow(() -> new NotFoundException("Vehicle not found: " + id));
        vehicle.setStatus("INACTIVE");
        vehicleRepository.save(vehicle);
    }

    public long countVehicles() {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return vehicleRepository.countByTenantId(tenantId);
    }

    public List<PricingResponse> listPricing(UUID vehicleId) {
        UUID tenantId = requireOwnedVehicle(vehicleId);
        return pricingRepository.findAllByVehicleIdAndActiveTrue(vehicleId)
                .stream()
                .filter(p -> p.getTenantId() == null || p.getTenantId().equals(tenantId))
                .map(this::toPricingResponse).toList();
    }

    @Transactional
    public PricingResponse addPricing(UUID vehicleId, PricingRequest request) {
        UUID tenantId = requireOwnedVehicle(vehicleId);
        VehiclePricing pricing = VehiclePricing.builder()
                .vehicleId(vehicleId)
                .tenantId(tenantId)
                .rateType(request.rateType())
                .amount(request.amount())
                .currency(request.currency() != null ? request.currency() : "COP")
                .build();

        pricingRepository.save(pricing);
        return toPricingResponse(pricing);
    }

    @Transactional
    public void removePricing(UUID pricingId) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        pricingRepository.findById(pricingId)
                .filter(p -> tenantId.equals(p.getTenantId()))
                .ifPresent(p -> {
                    p.setActive(false);
                    pricingRepository.save(p);
                });
    }

    public List<SeasonResponse> listSeasons() {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return seasonRepository.findAllByTenantIdAndActiveTrue(tenantId)
                .stream().map(this::toSeasonResponse).toList();
    }

    @Transactional
    public SeasonResponse createSeason(SeasonRequest request) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        if (request.endDate().isBefore(request.startDate())) {
            throw new IllegalArgumentException("endDate must not be before startDate");
        }
        if (request.multiplier().signum() <= 0) {
            throw new IllegalArgumentException("multiplier must be greater than zero");
        }
        PricingSeason season = PricingSeason.builder()
                .tenantId(tenantId)
                .name(request.name())
                .startDate(request.startDate())
                .endDate(request.endDate())
                .multiplier(request.multiplier())
                .build();

        seasonRepository.save(season);
        return toSeasonResponse(season);
    }

    @Transactional
    public void deleteSeason(UUID id) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        seasonRepository.findById(id)
                .filter(s -> tenantId.equals(s.getTenantId()))
                .ifPresent(s -> {
            s.setActive(false);
            seasonRepository.save(s);
        });
    }

    /** Comprueba que el vehículo es del tenant actual (BUG-FLE-01) y devuelve el tenant. */
    private UUID requireOwnedVehicle(UUID vehicleId) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        vehicleRepository.findById(vehicleId)
                .filter(v -> tenantId.equals(v.getTenantId()))
                .orElseThrow(() -> new NotFoundException("Vehicle not found: " + vehicleId));
        return tenantId;
    }

    private VehicleResponse toResponse(Vehicle v) {
        return new VehicleResponse(v.getId(), v.getType(), v.getBrand(), v.getModel(),
                v.getYear(), v.getPlate(), v.getColor(), v.getVin(), v.getSeats(),
                v.getTransmission(), v.getFuelType(), v.getDailyRate(), v.getHourlyRate(),
                v.getWeeklyRate(), v.getMonthlyRate(), v.getStatus(), v.getDescription(),
                v.getImages(), v.getFeatures(), v.getCreatedAt());
    }

    private PricingResponse toPricingResponse(VehiclePricing p){
        return new PricingResponse(p.getId(), p.getRateType(), p.getAmount(), p.getCurrency());
    }

    private SeasonResponse toSeasonResponse(PricingSeason s) {
        return new SeasonResponse(s.getId(), s.getName(), s.getStartDate(),
                s.getEndDate(), s.getMultiplier(), s.isActive());
    }

}
