package com.platform.fleet.repository;

import com.platform.fleet.domain.VehiclePricing;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface VehiclePricingRepository extends JpaRepository<VehiclePricing, UUID> {

    List<VehiclePricing> findAllByVehicleIdAndActiveTrue(UUID vehicleId);
    void deleteAllByVehicleId(UUID vehicleId);

}
