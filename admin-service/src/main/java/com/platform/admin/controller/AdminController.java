package com.platform.admin.controller;

import com.platform.admin.dto.AdminMetricsResponse;
import com.platform.admin.dto.PlanUpdateRequest;
import com.platform.admin.service.AdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

    @GetMapping("/metrics")
    public ResponseEntity<AdminMetricsResponse> getMetrics() {
        return ResponseEntity.ok(adminService.getMetrics());
    }

    @GetMapping("/tenants")
    public ResponseEntity<List<Map<String, Object>>> getAllTenants() {
        return ResponseEntity.ok(adminService.getAllTenants());
    }

    @GetMapping("/tenants/{id}")
    public ResponseEntity<Map<String, Object>> getTenantById(@PathVariable String id) {
        return ResponseEntity.ok(adminService.getTenantById(id));
    }

    @PatchMapping("/tenants/{id}/status")
    public ResponseEntity<Void> toggleTenantStatus(
            @PathVariable String id,
            @RequestParam boolean active
    ) {
        adminService.toggleTenantStatus(id, active);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/plans")
    public ResponseEntity<List<Map<String, Object>>> getAllPlans() {
        return ResponseEntity.ok(adminService.getAllPlans());
    }

    @PutMapping("/plans/{planId}")
    public ResponseEntity<Map<String, Object>> updatePlan(
            @PathVariable String planId,
            @RequestBody PlanUpdateRequest request
            ) {
        return ResponseEntity.ok(adminService.updatePlan(planId, request));
    }

    @GetMapping("/subscriptions")
    public ResponseEntity<List<Map<String, Object>>> getAllSubscriptions() {
        return ResponseEntity.ok(adminService.getAllSubscriptions());
    }

    @PostMapping("/subscriptions/{tenantId}/override")
    public ResponseEntity<Void> overridePlan(
            @PathVariable String tenantId,
            @RequestParam String planName
    ) {
        adminService.overridePlan(tenantId, planName);
        return ResponseEntity.noContent().build();
    }

}
