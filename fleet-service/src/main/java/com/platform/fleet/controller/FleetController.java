package com.platform.fleet.controller;

import com.platform.fleet.dto.*;
import com.platform.fleet.service.FleetService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/fleet")
@RequiredArgsConstructor
public class FleetController {

    private final FleetService fleetService;

    @GetMapping("/vehicles")
    public ResponseEntity<List<VehicleResponse>> list(
            @RequestParam(required = false) String status
    ) {
        return ResponseEntity.ok(fleetService.listVehicles(status));
    }

    @GetMapping("/vehicles/{id}")
    public ResponseEntity<VehicleResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(fleetService.getById(id));
    }

    @PostMapping("/vehicles")
    public ResponseEntity<VehicleResponse> create(
            @Valid @RequestBody CreateVehicleRequest request
            ) {
        return ResponseEntity.ok(fleetService.create(request));
    }


    @PutMapping("/vehicles/{id}")
    public ResponseEntity<VehicleResponse> create(
            @PathVariable UUID id,
            @RequestBody UpdateVehicleRequest request
    ) {
        return ResponseEntity.ok(fleetService.update(id, request));
    }

    @PatchMapping("/vehicles/{id}/status")
    public ResponseEntity<Void> updateStatus(
            @PathVariable UUID id,
            @RequestParam String status
    ) {
        fleetService.updateStatus(id, status);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/vehicles/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        fleetService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/vehicles/count")
    public ResponseEntity<Long> count() {
        return ResponseEntity.ok(fleetService.countVehicles());
    }

    @GetMapping("/vehicles/{id}/pricing")
    public ResponseEntity<List<PricingResponse>> listPricing(@PathVariable UUID id) {
        return ResponseEntity.ok(fleetService.listPricing(id));
    }

    @PostMapping("/vehicles/{id}/pricing")
    public ResponseEntity<PricingResponse> addPricing(
            @PathVariable UUID id,
            @Valid @RequestBody PricingRequest request
            ) {
        return ResponseEntity.ok(fleetService.addPricing(id, request));
    }

    @DeleteMapping("/vehicles/pricing/{pricingId}")
    public ResponseEntity<Void> removePricing(@PathVariable UUID pricingId) {
        fleetService.removePricing(pricingId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/seasons")
    public ResponseEntity<List<SeasonResponse>> listSeasons() {
        return ResponseEntity.ok(fleetService.listSeasons());
    }

    @PostMapping("/seasons")
    public ResponseEntity<SeasonResponse> createSeason(
            @Valid @RequestBody SeasonRequest request
    ){
        return ResponseEntity.ok(fleetService.createSeason(request));
    }

    @DeleteMapping("/seasons/{id}")
    public ResponseEntity<Void> deleteSeason(@PathVariable UUID id) {
        fleetService.deleteSeason(id);
        return ResponseEntity.noContent().build();
    }
}
