package com.platform.payment.gateway;

import com.platform.payment.config.TenantContext;
import com.platform.payment.domain.TenantPaymentConfig;
import com.platform.payment.repository.TenantPaymentConfigRepository;
import com.platform.payment.service.EncryptionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GatewayFactoryTest {

    @Mock TenantPaymentConfigRepository configRepository;
    @Mock EncryptionService encryptionService;
    @InjectMocks GatewayFactory factory;

    private final UUID tenantId = UUID.randomUUID();

    @BeforeEach
    void setTenant() {
        TenantContext.setTenantId(tenantId.toString());
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void stripeConfig_returnsStripeGatewayWithDecryptedKey() {
        when(configRepository.findByTenantIdAndActiveTrue(tenantId)).thenReturn(Optional.of(
                TenantPaymentConfig.builder().gatewayType("STRIPE").secretKey("encrypted").build()));
        when(encryptionService.decrypt("encrypted", tenantId)).thenReturn("sk_test_plain");

        PaymentGateway gateway = factory.getGateway();

        assertThat(gateway).isInstanceOf(StripeGateway.class);
        assertThat(gateway.getType()).isEqualTo("STRIPE");
        assertThat(ReflectionTestUtils.getField(gateway, "secretKey")).isEqualTo("sk_test_plain");
    }

    @Test
    void noConfig_throwsHelpfulError() {
        when(configRepository.findByTenantIdAndActiveTrue(tenantId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> factory.getGateway())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No payment gateway configured");
    }

    @Test
    void unsupportedGateway_throws() {
        when(configRepository.findByTenantIdAndActiveTrue(tenantId)).thenReturn(Optional.of(
                TenantPaymentConfig.builder().gatewayType("PAYU").secretKey("enc").build()));
        when(encryptionService.decrypt("enc", tenantId)).thenReturn("x");

        assertThatThrownBy(() -> factory.getGateway())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unsupported gateway type: PAYU");
    }
}
