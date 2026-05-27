package com.platform.payment.service;

import com.platform.payment.config.TenantContext;
import com.platform.payment.domain.TenantPaymentConfig;
import com.platform.payment.dto.ConfigurationGatewayRequest;
import com.platform.payment.dto.GatewayConfigResponse;
import com.platform.payment.repository.TenantPaymentConfigRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class GatewayConfigService {

    private final TenantPaymentConfigRepository configRepository;
    private final EncryptionService encryptionService;

    @Transactional
    public GatewayConfigResponse configure(ConfigurationGatewayRequest request) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());

        String encryptedSecret = encryptionService.encrypt(request.secretKey(), tenantId);
        String encryptedWebhook = request.webhookSecret() != null
                ? encryptionService.encrypt(request.webhookSecret(), tenantId)
                : null;

        TenantPaymentConfig config = configRepository
                .findByTenantIdAndActiveTrue(tenantId)
                .orElse(TenantPaymentConfig.builder()
                        .tenantId(tenantId)
                        .build()
                );

        config.setGatewayType(request.gatewayType());
        config.setPublicKey(request.publicKey());
        config.setSecretKey(encryptedSecret);
        config.setWebhookSecret(encryptedWebhook);
        config.setMode(request.mode() != null ? request.mode() : "sandbox");
        config.setActive(true);

        configRepository.save(config);
        log.info("Gateway configured for tenant {}: {}", tenantId, request.gatewayType());

        return new GatewayConfigResponse(
                config.getGatewayType(),
                config.getPublicKey(),
                config.getMode(),
                true,
                true
        );
    }

    public GatewayConfigResponse getConfig() {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return configRepository.findByTenantIdAndActiveTrue(tenantId)
                .map(c -> new GatewayConfigResponse(
                        c.getGatewayType(),
                        c.getPublicKey(),
                        c.getMode(),
                        c.isActive(),
                        true
                ))
                .orElse(new GatewayConfigResponse(null, null, null, false, false));
    }
}
