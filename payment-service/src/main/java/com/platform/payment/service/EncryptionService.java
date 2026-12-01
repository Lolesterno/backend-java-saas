package com.platform.payment.service;

import com.platform.payment.domain.EncryptionKey;
import com.platform.payment.repository.EncryptionKeyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

/**
 * Cifrado AES-256-GCM de secretos por tenant (p. ej. la secret key de Stripe del tenant).
 *
 * <ul>
 *   <li>Cada cifrado usa un IV aleatorio de 12 bytes que viaja con el texto cifrado:
 *       {@code v2:base64(iv || ciphertext+tag)}. Reutilizar el IV en GCM rompe la confidencialidad
 *       y la integridad (BUG-PAY-01).</li>
 *   <li>La clave de cada tenant se guarda envuelta con la master key: {@code w1:base64(iv || clave cifrada)}.</li>
 *   <li>Compatibilidad: se siguen descifrando los textos antiguos (IV fijo del tenant) y las claves
 *       antiguas guardadas en claro. Al reconfigurar la pasarela se vuelven a cifrar en el formato nuevo.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EncryptionService {

    private final EncryptionKeyRepository encryptionKeyRepository;
    private final SecretKey masterSecretKey;

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_TAG_LENGTH = 128;
    private static final int GCM_IV_LENGTH = 12;
    private static final String CIPHER_V2 = "v2:";
    private static final String WRAPPED_KEY = "w1:";

    private final SecureRandom random = new SecureRandom();

    public String encrypt(String plainText, UUID tenantId) {
        try {
            SecretKey key = unwrapKey(getOrCreateKey(tenantId).getKeyValue());
            return CIPHER_V2 + Base64.getEncoder().encodeToString(seal(key, plainText.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new RuntimeException("Encryption failed", e);
        }
    }

    public String decrypt(String encryptedText, UUID tenantId) {
        try {
            EncryptionKey tenantKey = encryptionKeyRepository
                    .findByTenantIdAndActiveTrue(tenantId)
                    .orElseThrow(() -> new RuntimeException("Encryption key not found"));
            SecretKey key = unwrapKey(tenantKey.getKeyValue());

            byte[] plain;
            if (encryptedText.startsWith(CIPHER_V2)) {
                plain = open(key, Base64.getDecoder().decode(encryptedText.substring(CIPHER_V2.length())));
            } else {
                // Formato antiguo: IV fijo guardado en la clave del tenant
                byte[] iv = Base64.getDecoder().decode(tenantKey.getIvValue());
                Cipher cipher = Cipher.getInstance(ALGORITHM);
                cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
                plain = cipher.doFinal(Base64.getDecoder().decode(encryptedText));
            }
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("Decryption Failed", e);
        }
    }

    private EncryptionKey getOrCreateKey(UUID tenantId) {
        return encryptionKeyRepository.findByTenantIdAndActiveTrue(tenantId)
                .orElseGet(() -> createTenantKey(tenantId));
    }

    private EncryptionKey createTenantKey(UUID tenantId) {
        try {
            KeyGenerator keyGen = KeyGenerator.getInstance("AES");
            keyGen.init(256, random);
            SecretKey key = keyGen.generateKey();

            // La columna iv_value es NOT NULL; ya solo se usa para descifrar datos antiguos.
            byte[] legacyIv = new byte[GCM_IV_LENGTH];
            random.nextBytes(legacyIv);

            EncryptionKey encryptionKey = EncryptionKey.builder()
                    .tenantId(tenantId)
                    .keyValue(WRAPPED_KEY + Base64.getEncoder().encodeToString(seal(masterSecretKey, key.getEncoded())))
                    .ivValue(Base64.getEncoder().encodeToString(legacyIv))
                    .build();

            return encryptionKeyRepository.save(encryptionKey);
        } catch (Exception e) {
            throw new RuntimeException("Key generation failed", e);
        }
    }

    private SecretKey unwrapKey(String storedKey) throws Exception {
        byte[] keyBytes = storedKey.startsWith(WRAPPED_KEY)
                ? open(masterSecretKey, Base64.getDecoder().decode(storedKey.substring(WRAPPED_KEY.length())))
                : Base64.getDecoder().decode(storedKey); // clave antigua guardada en claro
        return new SecretKeySpec(keyBytes, "AES");
    }

    /** iv aleatorio || AES-GCM(data). */
    private byte[] seal(SecretKey key, byte[] data) throws Exception {
        byte[] iv = new byte[GCM_IV_LENGTH];
        random.nextBytes(iv);
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
        byte[] encrypted = cipher.doFinal(data);
        return ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
    }

    private byte[] open(SecretKey key, byte[] ivAndCipher) throws Exception {
        if (ivAndCipher.length <= GCM_IV_LENGTH) {
            throw new IllegalArgumentException("Ciphertext too short");
        }
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, ivAndCipher, 0, GCM_IV_LENGTH));
        return cipher.doFinal(ivAndCipher, GCM_IV_LENGTH, ivAndCipher.length - GCM_IV_LENGTH);
    }
}
