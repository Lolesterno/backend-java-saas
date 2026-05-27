package com.platform.payment.gateway;

import com.platform.payment.config.TenantContext;
import com.platform.payment.domain.TenantPaymentConfig;
import com.platform.payment.repository.TenantPaymentConfigRepository;
import com.platform.payment.service.EncryptionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class GatewayFactory {

    private final TenantPaymentConfigRepository configRepository;
    private final EncryptionService encryptionService;

    public PaymentGateway getGateway() {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());

        TenantPaymentConfig config = configRepository
                .findByTenantIdAndActiveTrue(tenantId)
                .orElseThrow(() -> new IllegalStateException(
                        "No payment gateway configured for tenant: " + tenantId +
                                ". Please configure a payment gateway in Settings."
                ));

        String decryptedKey = encryptionService.decrypt(config.getSecretKey(), tenantId);

        return switch (config.getGatewayType()) {
            case "STRIPE" -> new StripeGateway(decryptedKey);
            default -> throw new IllegalStateException(
                    "Unsupported gateway type: " + config.getGatewayType()
            );
        };
    }

}
