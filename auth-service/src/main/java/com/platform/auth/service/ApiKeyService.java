package com.platform.auth.service;

import com.platform.shared.error.NotFoundException;

import com.platform.auth.domain.ApiKey;
import com.platform.auth.domain.User;
import com.platform.auth.dto.ApiKeyResponse;
import com.platform.auth.dto.ValidateResponse;
import com.platform.auth.repository.ApiKeyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApiKeyService {

    private final ApiKeyRepository apiKeyRepository;

    @Transactional
    public ApiKeyResponse create(User user, String name, String environment) {
        String prefix = "live".equals(environment) ? "sk_live_" : "sk_sandbox_";
        String rawKey = prefix + generateToken();
        String keyHash = hash(rawKey);

        log.info("Informacion del usuario [{}, {}, {}] ", user, name, environment);

        ApiKey apiKey = ApiKey.builder()
                .user(user)
                .name(name)
                .keyHash(keyHash)
                .prefix(prefix)
                .environment(environment)
                .build();

        log.info("Key Generated: {}", apiKey);
        apiKeyRepository.save(apiKey);

        return new ApiKeyResponse(apiKey.getId(), name, environment, rawKey, apiKey.getCreatedAt());
    }

    @Transactional
    public void revoke(UUID keyId, UUID tenantId) {
        ApiKey key = apiKeyRepository.findById(keyId)
                .orElseThrow(() -> new NotFoundException("API key not found"));
        key.setActive(false);
        apiKeyRepository.save(key);
    }

    public List<ApiKeyResponse> list(UUID tenantId) {
        return apiKeyRepository.findAllByActiveTrue().stream()
                .map(k -> new ApiKeyResponse(k.getId(), k.getName(), k.getEnvironment(), null, k.getCreatedAt()))
                .toList();
    }

    /**
     * Valida una API key en el schema del tenant actual (lo fija TenantInterceptor a partir de X-Tenant-Id).
     * Solo se compara el hash SHA-256, nunca la key en claro. Una key de otro tenant no existe en este schema.
     */
    @Transactional
    public ValidateResponse validate(String rawKey, UUID tenantId) {
        if (rawKey == null || tenantId == null
                || !(rawKey.startsWith("sk_live_") || rawKey.startsWith("sk_sandbox_"))) {
            return ValidateResponse.invalid();
        }
        return apiKeyRepository.findByKeyHashAndActiveTrue(hash(rawKey))
                .map(key -> {
                    key.setLastUsedAt(OffsetDateTime.now());
                    apiKeyRepository.save(key);
                    return new ValidateResponse(true, key.getUserId(), tenantId, "API_KEY", "API_KEY");
                })
                .orElseGet(ValidateResponse::invalid);
    }

    private String generateToken() {
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(bytes);
        } catch (Exception e) {
            throw new RuntimeException("Hashing failed", e);
        }
    }

}
