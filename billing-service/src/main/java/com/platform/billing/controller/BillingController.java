package com.platform.billing.controller;

import com.platform.billing.dto.*;
import com.platform.billing.service.BillingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/billing")
@RequiredArgsConstructor
public class BillingController {

    private final BillingService billingService;

    @GetMapping("/plans")
    public ResponseEntity<List<PlanResponse>> listPlans() {
        return ResponseEntity.ok(billingService.listPlans());
    }

    @GetMapping("/subscriptions/{tenantId}")
    public ResponseEntity<SubscriptionResponse> getSubscription(@PathVariable UUID tenantId) {
        return ResponseEntity.ok(billingService.getSubscription(tenantId));
    }

    @PostMapping("/checkout")
    public ResponseEntity<CheckoutResponse> checkout(
            @Valid @RequestBody CheckoutRequest request,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader(value = "X-Tenant-Email", required = false) String email
            ) {
        return ResponseEntity.ok(billingService.checkout(
                    UUID.fromString(tenantId),
                    email != null ? email : "tenant@platform.com",
                    request
                ));
    }

    @PostMapping("/activate")
    public ResponseEntity<SubscriptionResponse> activate(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam String paymentIntentId,
            @RequestParam String planName
    ) {
        return ResponseEntity.ok(billingService.activatePlan(
                UUID.fromString(tenantId), paymentIntentId, planName
        ));
    }

    /** Solo admins de plataforma: el gateway fija X-User-Type a partir del token. */
    @PostMapping("/admin/subscriptions/{tenantId}/override")
    public ResponseEntity<SubscriptionResponse> adminOverride(
            @PathVariable UUID tenantId,
            @RequestParam String planName,
            @RequestHeader(value = "X-User-Type", required = false) String userType
    ) {
        if (!"ADMIN".equals(userType)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Platform admin required");
        }
        return ResponseEntity.ok(billingService.overridePlan(tenantId, planName));
    }

    @GetMapping("/subscriptions")
    public ResponseEntity<List<SubscriptionResponse>> getAllSubscriptions() {
        return ResponseEntity.ok(billingService.getAllSubscriptions());
    }


}
