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
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class EncryptionService {

    private final EncryptionKeyRepository encryptionKeyRepository;
    private final SecretKey masterSecretKey;

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_TAG_LENGTH = 128;
    private static final int GCM_IV_LENGTH = 12;

    public String encrypt(String plainText, UUID tenantId) {
        try {
            EncryptionKey tenantKey = getOrCreateKey(tenantId);
            SecretKey key = decodeKey(tenantKey.getKeyValue());
            byte[] iv = Base64.getDecoder().decode(tenantKey.getIvValue());

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            byte[] encrypted = cipher.doFinal(plainText.getBytes());
            return Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            throw new RuntimeException("Encryption failed", e);
        }
    }

    public String decrypt(String encryptedText, UUID tenantId) {
        try {
            EncryptionKey tenantKey = encryptionKeyRepository
                    .findByTenantIdAndActiveTrue(tenantId)
                    .orElseThrow(() -> new RuntimeException("Encryption key not found"));

            SecretKey key = decodeKey(tenantKey.getKeyValue());
            byte[] iv = Base64.getDecoder().decode(tenantKey.getIvValue());

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            byte[] decrypted = cipher.doFinal(Base64.getDecoder().decode(encryptedText));
            return new String(decrypted);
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
            keyGen.init(256, new SecureRandom());
            SecretKey key = keyGen.generateKey();

            byte[] iv = new byte[GCM_IV_LENGTH];
            new SecureRandom().nextBytes(iv);

            EncryptionKey encryptionKey = EncryptionKey.builder()
                    .tenantId(tenantId)
                    .keyValue(Base64.getEncoder().encodeToString(key.getEncoded()))
                    .ivValue(Base64.getEncoder().encodeToString(iv))
                    .build();

            return encryptionKeyRepository.save(encryptionKey);
        } catch (Exception e) {
            throw new RuntimeException("Key generation failed", e);
        }
    }

    private SecretKey decodeKey(String encodeKey){
        byte[] keyBytes = Base64.getDecoder().decode(encodeKey);
        return new SecretKeySpec(keyBytes, "AES");
    }

}
