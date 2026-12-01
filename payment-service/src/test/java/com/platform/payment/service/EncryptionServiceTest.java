package com.platform.payment.service;

import com.platform.payment.domain.EncryptionKey;
import com.platform.payment.repository.EncryptionKeyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Usa criptografía real (AES-256-GCM); solo el repositorio de claves está simulado en memoria.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EncryptionServiceTest {

    @Mock EncryptionKeyRepository keyRepository;

    private final Map<UUID, EncryptionKey> keys = new HashMap<>();
    private EncryptionService encryptionService;

    @BeforeEach
    void setUp() {
        SecretKey master = new SecretKeySpec(new byte[32], "AES");
        encryptionService = new EncryptionService(keyRepository, master);
        when(keyRepository.findByTenantIdAndActiveTrue(any()))
                .thenAnswer(inv -> Optional.ofNullable(keys.get(inv.<UUID>getArgument(0))));
        when(keyRepository.save(any(EncryptionKey.class))).thenAnswer(inv -> {
            EncryptionKey k = inv.getArgument(0);
            keys.put(k.getTenantId(), k);
            return k;
        });
    }

    @Test
    void encryptThenDecrypt_returnsOriginal() {
        UUID tenant = UUID.randomUUID();

        String cipher = encryptionService.encrypt("sk_test_secret_123", tenant);

        assertThat(cipher).isNotEqualTo("sk_test_secret_123");
        assertThat(encryptionService.decrypt(cipher, tenant)).isEqualTo("sk_test_secret_123");
    }

    @Test
    @DisplayName("La primera vez se genera una clave AES-256 por tenant, guardada envuelta con la master key")
    void firstEncryption_createsTenantKey() {
        UUID tenant = UUID.randomUUID();

        encryptionService.encrypt("x", tenant);

        EncryptionKey key = keys.get(tenant);
        assertThat(key).isNotNull();
        // La clave del tenant se guarda envuelta con la master key: iv(12) + clave(32) + tag(16)
        assertThat(key.getKeyValue()).startsWith("w1:");
        assertThat(Base64.getDecoder().decode(key.getKeyValue().substring(3))).hasSize(12 + 32 + 16);
        assertThat(Base64.getDecoder().decode(key.getIvValue())).hasSize(12);
        verify(keyRepository, times(1)).save(any());

        encryptionService.encrypt("y", tenant);
        verify(keyRepository, times(1)).save(any());
    }

    @Test
    void cipherFromOneTenant_cannotBeDecryptedByAnother() {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        String cipher = encryptionService.encrypt("secret", tenantA);
        encryptionService.encrypt("other", tenantB);

        assertThatThrownBy(() -> encryptionService.decrypt(cipher, tenantB))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Decryption Failed");
    }

    @Test
    void tamperedCipher_failsAuthentication() {
        UUID tenant = UUID.randomUUID();
        byte[] raw = Base64.getDecoder().decode(encryptionService.encrypt("secret", tenant).substring(3));
        raw[raw.length - 1] ^= 0x01;

        assertThatThrownBy(() -> encryptionService.decrypt("v2:" + Base64.getEncoder().encodeToString(raw), tenant))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void decryptWithoutTenantKey_fails() {
        assertThatThrownBy(() -> encryptionService.decrypt("AAAA", UUID.randomUUID()))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void handlesUnicode() {
        UUID tenant = UUID.randomUUID();
        assertThat(encryptionService.decrypt(encryptionService.encrypt("contraseña-ñ-€", tenant), tenant))
                .isEqualTo("contraseña-ñ-€");
    }

    @Test
    @DisplayName("BUG-PAY-01 corregido: IV aleatorio, el mismo texto produce cifrados distintos")
    void sameInputTwice_producesDifferentCiphertexts() {
        UUID tenant = UUID.randomUUID();

        assertThat(encryptionService.encrypt("secret", tenant))
                .isNotEqualTo(encryptionService.encrypt("secret", tenant));
    }

    @Test
    void ciphertextCarriesVersionAndIv() {
        String cipher = encryptionService.encrypt("secret", UUID.randomUUID());

        assertThat(cipher).startsWith("v2:");
        // iv(12) + "secret"(6) + tag(16)
        assertThat(Base64.getDecoder().decode(cipher.substring(3))).hasSize(12 + 6 + 16);
    }

    @Test
    @DisplayName("Compatibilidad: se descifran secretos y claves guardados en el formato antiguo")
    void legacyKeyAndCiphertext_stillDecrypt() throws Exception {
        UUID tenant = UUID.randomUUID();
        byte[] rawKey = new byte[32];
        byte[] iv = new byte[12];
        new java.security.SecureRandom().nextBytes(rawKey);
        new java.security.SecureRandom().nextBytes(iv);
        keys.put(tenant, EncryptionKey.builder().tenantId(tenant)
                .keyValue(Base64.getEncoder().encodeToString(rawKey))   // clave antigua en claro
                .ivValue(Base64.getEncoder().encodeToString(iv)).active(true).build());

        javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, new SecretKeySpec(rawKey, "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, iv));
        String legacy = Base64.getEncoder().encodeToString(cipher.doFinal("sk_legacy".getBytes()));

        assertThat(encryptionService.decrypt(legacy, tenant)).isEqualTo("sk_legacy");

        String reencrypted = encryptionService.encrypt("sk_legacy", tenant);
        assertThat(reencrypted).startsWith("v2:");
        assertThat(encryptionService.decrypt(reencrypted, tenant)).isEqualTo("sk_legacy");
    }

    @Test
    void wrongMasterKey_cannotUnwrapTenantKey() {
        UUID tenant = UUID.randomUUID();
        String cipher = encryptionService.encrypt("secret", tenant);

        byte[] otherMaster = new byte[32];
        otherMaster[0] = 1;
        EncryptionService otherService = new EncryptionService(keyRepository, new SecretKeySpec(otherMaster, "AES"));

        assertThatThrownBy(() -> otherService.decrypt(cipher, tenant)).isInstanceOf(RuntimeException.class);
    }
}
