package com.platform.customer.controller;

import com.platform.customer.dto.CreateCustomerRequest;
import com.platform.customer.dto.CustomerResponse;
import com.platform.customer.dto.UpdateCustomerRequest;
import com.platform.customer.service.CustomerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/customers")
@RequiredArgsConstructor
public class CustomerController {
    private final CustomerService customerService;

    @GetMapping("/customers")
    public ResponseEntity<List<CustomerResponse>> list(
            @RequestParam(required = false) String search
    ) {
        return ResponseEntity.ok(customerService.list());
    }

    @GetMapping("/customers/{id}")
    public ResponseEntity<CustomerResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(customerService.getById(id));
    }

    @PostMapping("/customers")
    public ResponseEntity<CustomerResponse> create(
            @Valid @RequestBody CreateCustomerRequest request
            ) {
        return ResponseEntity.ok(customerService.create(request));
    }

    @PutMapping("/customers/{id}")
    public ResponseEntity<CustomerResponse> update(
            @PathVariable UUID id,
            @RequestBody UpdateCustomerRequest request
            ) {
        return ResponseEntity.ok(customerService.update(id, request));
    }

    @PatchMapping("/customers/{id}/verify-license")
    public ResponseEntity<Void> verifyLicense(@PathVariable UUID id) {
        customerService.verifyLicense(id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/customers/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        customerService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/customers/count")
    public ResponseEntity<Long> count() {
        return ResponseEntity.ok(customerService.count());
    }
}
