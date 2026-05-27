package com.platform.payment.controller;

import com.platform.payment.config.TenantContext;
import com.platform.payment.dto.*;
import com.platform.payment.gateway.PaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @PostMapping("/intent")
    public ResponseEntity<PaymentIntentResponse> createIntent(
            @Valid @RequestBody PaymentIntentRequest request
    ) {
        return ResponseEntity.ok(paymentService.createPaymentIntent(request));
    }

    @PostMapping("/confirm/{paymentIntentId}")
    public ResponseEntity<ChargeResponse> confirm(
            @PathVariable String paymentIntentId
    ) {
        return ResponseEntity.ok(paymentService.confirmPayment(paymentIntentId));
    }

    @PostMapping("/refund/{paymentIntentId}")
    public ResponseEntity<ChargeResponse> refund(
            @PathVariable String paymentIntentId,
            @RequestParam(defaultValue = "requested_by_customer") String reason
    ) {
        return ResponseEntity.ok(paymentService.refund(paymentIntentId, reason));
    }

    @GetMapping("/transactions")
    public ResponseEntity<List<TransactionResponse>> transactions() {
        return ResponseEntity.ok(paymentService.listTransactions());
    }

}
