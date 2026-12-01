package com.platform.payment.service;

import com.platform.payment.config.TenantContext;
import com.platform.payment.domain.TenantPaymentConfig;
import com.platform.payment.dto.ConfigurationGatewayRequest;
import com.platform.payment.dto.GatewayConfigResponse;
import com.platform.payment.repository.TenantPaymentConfigRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GatewayConfigServiceTest {

    @Mock TenantPaymentConfigRepository configRepository;
    @Mock EncryptionService encryptionService;
    @InjectMocks GatewayConfigService service;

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
    void configure_newConfig_encryptsSecretsAndDefaultsToSandbox() {
        when(configRepository.findByTenantIdAndActiveTrue(tenantId)).thenReturn(Optional.empty());
        when(encryptionService.encrypt("sk_test", tenantId)).thenReturn("enc-sk");
        when(encryptionService.encrypt("whsec", tenantId)).thenReturn("enc-wh");

        GatewayConfigResponse response = service.configure(
                new ConfigurationGatewayRequest("STRIPE", "sk_test", "pk_test", "whsec", null));

        ArgumentCaptor<TenantPaymentConfig> captor = ArgumentCaptor.forClass(TenantPaymentConfig.class);
        verify(configRepository).save(captor.capture());
        TenantPaymentConfig saved = captor.getValue();
        assertThat(saved.getTenantId()).isEqualTo(tenantId);
        assertThat(saved.getSecretKey()).isEqualTo("enc-sk");
        assertThat(saved.getWebhookSecret()).isEqualTo("enc-wh");
        assertThat(saved.getMode()).isEqualTo("sandbox");
        assertThat(saved.isActive()).isTrue();

        assertThat(response).isEqualTo(new GatewayConfigResponse("STRIPE", "pk_test", "sandbox", true, true));
    }

    @Test
    void configure_existingConfig_isUpdatedWithoutWebhook() {
        TenantPaymentConfig existing = TenantPaymentConfig.builder().tenantId(tenantId)
                .gatewayType("STRIPE").secretKey("old").webhookSecret("old-wh").mode("sandbox").active(true).build();
        when(configRepository.findByTenantIdAndActiveTrue(tenantId)).thenReturn(Optional.of(existing));
        when(encryptionService.encrypt("sk_live", tenantId)).thenReturn("enc-live");

        service.configure(new ConfigurationGatewayRequest("STRIPE", "sk_live", "pk_live", null, "live"));

        assertThat(existing.getSecretKey()).isEqualTo("enc-live");
        assertThat(existing.getWebhookSecret()).isNull();
        assertThat(existing.getMode()).isEqualTo("live");
        verify(encryptionService, times(1)).encrypt(any(), any());
        verify(configRepository).save(existing);
    }

    @Test
    void getConfig_configured_neverExposesSecret() {
        when(configRepository.findByTenantIdAndActiveTrue(tenantId)).thenReturn(Optional.of(
                TenantPaymentConfig.builder().gatewayType("STRIPE").publicKey("pk").secretKey("enc")
                        .mode("live").active(true).build()));

        assertThat(service.getConfig()).isEqualTo(new GatewayConfigResponse("STRIPE", "pk", "live", true, true));
    }

    @Test
    void getConfig_notConfigured() {
        when(configRepository.findByTenantIdAndActiveTrue(tenantId)).thenReturn(Optional.empty());

        assertThat(service.getConfig()).isEqualTo(new GatewayConfigResponse(null, null, null, false, false));
    }

    @Test
    void withoutTenantContext_fails() {
        TenantContext.clear();

        assertThatThrownBy(() -> service.getConfig()).isInstanceOf(NullPointerException.class);
    }
}
