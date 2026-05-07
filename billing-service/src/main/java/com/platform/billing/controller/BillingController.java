package com.platform.billing.controller;

import com.platform.billing.dto.*;
import com.platform.billing.service.BillingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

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
    public ResponseEntity<SubscriptionResponse> getSubscription(@PathVariable UUID tenantID) {
        return ResponseEntity.ok(billingService.getSubscription(tenantID));
    }

    @PostMapping("/subscriptions")
    public ResponseEntity<SubscriptionResponse> create (
            @Valid @RequestBody CreateSubscriptionRequest req
            ) {
        return ResponseEntity.ok(billingService.create(req));
    }

    @PutMapping("/subscription/{tenantId}")
    public ResponseEntity<SubscriptionResponse> updatePlan(
            @PathVariable UUID tenantId,
            @Valid @RequestBody UpdateSubscriptionRequest request
            ) {
        return ResponseEntity.ok(billingService.updatePlan(tenantId, request));
    }

    @GetMapping("/usage/{tenantId}")
    public ResponseEntity<UsageResponse> getUsage (@PathVariable UUID tenantId) {
        return ResponseEntity.ok(billingService.getUsage(tenantId));
    }

    @GetMapping("/usage/{tenantId}/history")
    public ResponseEntity<List<UsageHistoryResponse>> getUsageHistory(@PathVariable UUID tenantId) {
        return ResponseEntity.ok(billingService.getUsageHistory(tenantId));
    }
}
