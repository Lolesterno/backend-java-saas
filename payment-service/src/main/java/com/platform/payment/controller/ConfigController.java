package com.platform.payment.controller;

import com.platform.payment.dto.ConfigurationGatewayRequest;
import com.platform.payment.dto.GatewayConfigResponse;
import com.platform.payment.service.GatewayConfigService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/payments/config")
@RequiredArgsConstructor
public class ConfigController {

    private final GatewayConfigService configService;

    @PostMapping("")
    public ResponseEntity<GatewayConfigResponse> configure(
            @Valid @RequestBody ConfigurationGatewayRequest request
            ) {
        return ResponseEntity.ok(configService.configure(request));
    }

    @GetMapping("")
    public ResponseEntity<GatewayConfigResponse> getConfig() {
        return ResponseEntity.ok(configService.getConfig());
    }

}
