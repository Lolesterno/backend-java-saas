package com.platform.auth.service;

import com.platform.shared.error.NotFoundException;

import com.platform.auth.domain.ApiKey;
import com.platform.auth.domain.User;
import com.platform.auth.dto.ApiKeyResponse;
import com.platform.auth.dto.ValidateResponse;
import com.platform.auth.repository.ApiKeyRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ApiKeyServiceTest {

    @Mock
    ApiKeyRepository apiKeyRepository;

    @InjectMocks
    ApiKeyService apiKeyService;

    private final User owner = User.builder()
            .id(UUID.randomUUID())
            .tenantId(UUID.randomUUID())
            .email("owner@acme.com")
            .password("x")
            .role("OWNER")
            .active(true)
            .build();

    private static String sha256Base64(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(digest);
    }

    @Test
    @DisplayName("Una key live usa prefijo sk_live_ y solo se guarda su hash SHA-256")
    void create_live_storesOnlyHash() throws Exception {
        ApiKeyResponse response = apiKeyService.create(owner, "Integración web", "live");

        ArgumentCaptor<ApiKey> captor = ArgumentCaptor.forClass(ApiKey.class);
        verify(apiKeyRepository).save(captor.capture());
        ApiKey saved = captor.getValue();

        assertThat(response.key()).startsWith("sk_live_");
        assertThat(response.name()).isEqualTo("Integración web");
        assertThat(response.environment()).isEqualTo("live");
        assertThat(saved.getPrefix()).isEqualTo("sk_live_");
        assertThat(saved.getUser()).isSameAs(owner);
        assertThat(saved.getKeyHash())
                .isNotEqualTo(response.key())
                .isEqualTo(sha256Base64(response.key()));
    }

    @Test
    void create_anyOtherEnvironment_usesSandboxPrefix() {
        ApiKeyResponse response = apiKeyService.create(owner, "Pruebas", "sandbox");

        assertThat(response.key()).startsWith("sk_sandbox_");
        assertThat(response.environment()).isEqualTo("sandbox");
    }

    @Test
    void create_generatesDifferentKeysEachTime() {
        String first = apiKeyService.create(owner, "a", "live").key();
        String second = apiKeyService.create(owner, "b", "live").key();

        assertThat(first).isNotEqualTo(second);
        // 24 bytes aleatorios en base64url sin padding = 32 caracteres
        assertThat(first.substring("sk_live_".length())).hasSize(32);
    }

    @Test
    void revoke_unknownKey_throws() {
        UUID id = UUID.randomUUID();
        when(apiKeyRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> apiKeyService.revoke(id, owner.getTenantId()))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("API key not found");
        verify(apiKeyRepository, never()).save(any());
    }

    @Test
    void revoke_existingKey_deactivatesIt() {
        UUID id = UUID.randomUUID();
        ApiKey key = ApiKey.builder().id(id).active(true).build();
        when(apiKeyRepository.findById(id)).thenReturn(Optional.of(key));

        apiKeyService.revoke(id, owner.getTenantId());

        assertThat(key.isActive()).isFalse();
        verify(apiKeyRepository).save(key);
    }

    @Test
    @DisplayName("El listado nunca expone la key en claro")
    void list_neverExposesRawKey() {
        ApiKey k1 = ApiKey.builder().id(UUID.randomUUID()).name("web").environment("live").keyHash("h1").build();
        ApiKey k2 = ApiKey.builder().id(UUID.randomUUID()).name("qa").environment("sandbox").keyHash("h2").build();
        when(apiKeyRepository.findAllByActiveTrue()).thenReturn(List.of(k1, k2));

        List<ApiKeyResponse> result = apiKeyService.list(owner.getTenantId());

        assertThat(result).extracting(ApiKeyResponse::name).containsExactly("web", "qa");
        assertThat(result).extracting(ApiKeyResponse::key).containsOnlyNulls();
    }

    @Test
    @DisplayName("BUG-GW-03: una API key activa se valida por su hash en el schema del tenant")
    void validate_activeKey_returnsOwnerAndTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        ApiKey key = ApiKey.builder().id(UUID.randomUUID()).userId(ownerId).active(true).build();
        when(apiKeyRepository.findByKeyHashAndActiveTrue(sha256Base64("sk_live_abc"))).thenReturn(Optional.of(key));

        ValidateResponse response = apiKeyService.validate("sk_live_abc", tenantId);

        assertThat(response).isEqualTo(new ValidateResponse(true, ownerId, tenantId, "API_KEY", "API_KEY"));
        assertThat(key.getLastUsedAt()).isNotNull();
        verify(apiKeyRepository).save(key);
    }

    @Test
    void validate_unknownOrRevokedKey_isInvalid() {
        when(apiKeyRepository.findByKeyHashAndActiveTrue(any())).thenReturn(Optional.empty());

        assertThat(apiKeyService.validate("sk_live_abc", UUID.randomUUID())).isEqualTo(ValidateResponse.invalid());
    }

    @Test
    void validate_malformedKeyOrMissingTenant_isInvalidWithoutLookup() {
        assertThat(apiKeyService.validate("eyJhbGciOi.jwt.token", UUID.randomUUID()).valid()).isFalse();
        assertThat(apiKeyService.validate(null, UUID.randomUUID()).valid()).isFalse();
        assertThat(apiKeyService.validate("sk_live_abc", null).valid()).isFalse();
        verifyNoInteractions(apiKeyRepository);
    }

    @Test
    void createdKey_canBeValidated() {
        UUID tenantId = UUID.randomUUID();
        ArgumentCaptor<ApiKey> captor = ArgumentCaptor.forClass(ApiKey.class);
        String raw = apiKeyService.create(owner, "web", "live").key();
        verify(apiKeyRepository).save(captor.capture());
        when(apiKeyRepository.findByKeyHashAndActiveTrue(captor.getValue().getKeyHash()))
                .thenReturn(Optional.of(captor.getValue()));

        assertThat(apiKeyService.validate(raw, tenantId).valid()).isTrue();
    }
}
