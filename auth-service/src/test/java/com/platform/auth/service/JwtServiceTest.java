package com.platform.auth.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.security.WeakKeyException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class JwtServiceTest {

    public static final String SECRET = "test_secret_key_must_be_at_least_256_bits_long_for_hs256_ok";
    static final String OTHER_SECRET = "another_secret_key_must_be_at_least_256_bits_long_for_hs256";

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(SECRET, 900);
    }

    @Test
    @DisplayName("El access token incluye subject, tenantId, email y rol")
    void generateAccessToken_containsClaims() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, tenantId, "owner@acme.com", "OWNER");
        Claims claims = jwtService.validateAndParse(token);

        assertThat(claims.getSubject()).isEqualTo(userId.toString());
        assertThat(claims.get("tenantId", String.class)).isEqualTo(tenantId.toString());
        assertThat(claims.get("email", String.class)).isEqualTo("owner@acme.com");
        assertThat(claims.get("role", String.class)).isEqualTo("OWNER");
        assertThat(claims.get("type", String.class)).isNull();
        assertThat(claims.getExpiration()).isAfter(claims.getIssuedAt());
    }

    @Test
    @DisplayName("La expiración se calcula en segundos a partir de la configuración")
    void generateAccessToken_expirationUsesSeconds() {
        String token = jwtService.generateAccessToken(UUID.randomUUID(), UUID.randomUUID(), "a@b.com", "OWNER");
        Claims claims = jwtService.validateAndParse(token);

        long ttlMillis = claims.getExpiration().getTime() - claims.getIssuedAt().getTime();
        // 900 s = 900_000 ms (tolerancia por el redondeo a segundos de JWT)
        assertThat(ttlMillis).isBetween(899_000L, 901_000L);
    }

    @Test
    @DisplayName("El token de admin marca type=ADMIN e incluye el nombre, sin tenantId")
    void generateAdminToken_containsAdminClaims() {
        UUID adminId = UUID.randomUUID();

        String token = jwtService.generateAdminToken(adminId, "admin@platform.com", "SUPER_ADMIN", "Ada");
        Claims claims = jwtService.validateAndParse(token);

        assertThat(claims.getSubject()).isEqualTo(adminId.toString());
        assertThat(claims.get("type", String.class)).isEqualTo("ADMIN");
        assertThat(claims.get("name", String.class)).isEqualTo("Ada");
        assertThat(claims.get("role", String.class)).isEqualTo("SUPER_ADMIN");
        assertThat(claims.get("tenantId")).isNull();
    }

    @Test
    void isValid_trueForFreshToken() {
        String token = jwtService.generateAccessToken(UUID.randomUUID(), UUID.randomUUID(), "a@b.com", "OWNER");
        assertThat(jwtService.isValid(token)).isTrue();
    }

    @Test
    void isValid_falseForTokenSignedWithAnotherKey() {
        String foreign = new JwtService(OTHER_SECRET, 900)
                .generateAccessToken(UUID.randomUUID(), UUID.randomUUID(), "a@b.com", "OWNER");
        assertThat(jwtService.isValid(foreign)).isFalse();
    }

    @Test
    void isValid_falseForTamperedToken() {
        String token = jwtService.generateAccessToken(UUID.randomUUID(), UUID.randomUUID(), "a@b.com", "OWNER");
        String[] parts = token.split("\\.");
        String tampered = parts[0] + "." + parts[1] + "x." + parts[2];
        assertThat(jwtService.isValid(tampered)).isFalse();
    }

    @Test
    void isValid_falseForExpiredToken() {
        JwtService expiring = new JwtService(SECRET, -10);
        String token = expiring.generateAccessToken(UUID.randomUUID(), UUID.randomUUID(), "a@b.com", "OWNER");
        assertThat(jwtService.isValid(token)).isFalse();
    }

    @Test
    void isValid_falseForGarbageNullOrEmpty() {
        assertThat(jwtService.isValid("not-a-jwt")).isFalse();
        assertThat(jwtService.isValid("")).isFalse();
        assertThat(jwtService.isValid(null)).isFalse();
    }

    @Test
    @DisplayName("Un secreto de menos de 256 bits es rechazado al arrancar")
    void constructor_rejectsWeakSecret() {
        assertThatThrownBy(() -> new JwtService("short", 900))
                .isInstanceOf(WeakKeyException.class);
    }
}
