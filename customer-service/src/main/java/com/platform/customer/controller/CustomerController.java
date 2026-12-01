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

    @GetMapping("")
    public ResponseEntity<List<CustomerResponse>> list(
            @RequestParam(required = false) String search
    ) {
        // BUG-CUS-01: el parámetro search se ignoraba
        if (search != null && !search.isBlank()) {
            return ResponseEntity.ok(customerService.search(search.trim()));
        }
        return ResponseEntity.ok(customerService.list());
    }

    @GetMapping("/{id}")
    public ResponseEntity<CustomerResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(customerService.getById(id));
    }

    @PostMapping("")
    public ResponseEntity<CustomerResponse> create(
            @Valid @RequestBody CreateCustomerRequest request
            ) {
        return ResponseEntity.ok(customerService.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<CustomerResponse> update(
            @PathVariable UUID id,
            @RequestBody UpdateCustomerRequest request
            ) {
        return ResponseEntity.ok(customerService.update(id, request));
    }

    @PatchMapping("/{id}/verify-license")
    public ResponseEntity<Void> verifyLicense(@PathVariable UUID id) {
        customerService.verifyLicense(id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        customerService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/count")
    public ResponseEntity<Long> count() {
        return ResponseEntity.ok(customerService.count());
    }
}
