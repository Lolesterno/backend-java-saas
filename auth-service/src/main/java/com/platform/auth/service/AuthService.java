package com.platform.auth.service;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.UnauthorizedException;

import com.platform.auth.domain.RefreshToken;
import com.platform.auth.domain.User;
import com.platform.auth.dto.*;
import com.platform.auth.repository.RefreshTokenRepository;
import com.platform.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final StringRedisTemplate redisTemplate;


    @Value("${jwt.refresh-token-expiration}")
    private long refreshExpirationSeconds;

    @Value("${jwt.access-token-expiration}")
    private long accessExpirationSeconds;


    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw new ConflictException("Email already registered");
        }

        User user = User.builder()
                .email(request.email())
                .password(passwordEncoder.encode(request.password()))
                .tenantId(UUID.randomUUID())
                .role("OWNER")
                .active(true)
                .build();
        userRepository.save(user);

        redisTemplate.opsForStream().add(
                "stream:user:registered",
                Map.of(
                        "eventType", "USER_REGISTERED",
                        "userId", user.getId().toString(),
                        "tenantId", user.getTenantId().toString(),
                        "email", user.getEmail()
                )
        );

        return buildAuthResponse(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email(), request.password())
        );
        User user = userRepository.findByEmail(request.email())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        return buildAuthResponse(user);
    }

    @Transactional
    public AuthResponse refresh(RefreshRequest request) {
        String tokenHash = hash(request.refreshToken());
        RefreshToken stored = refreshTokenRepository
                .findByTokenHashAndRevokedFalse(tokenHash)
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh Token"));

        if(stored.isExpired()) {
            throw new UnauthorizedException("Refresh Token Expired");
        }

        stored.setRevoked(true);
        refreshTokenRepository.save(stored);

        return buildAuthResponse(stored.getUser());
    }

    @Transactional
    public void logout(String accessToken, UUID userId) {
        redisTemplate.opsForValue().set(
                "blacklist:" + accessToken,
                "1",
                accessExpirationSeconds,
                TimeUnit.SECONDS
        );
        refreshTokenRepository.revokeAllByUserId(userId);
    }

    public ValidateResponse validate(String token) {
        if(!jwtService.isValid(token)) {
            return ValidateResponse.invalid();
        }
        String blackListKey = "blacklist:" + token;
        if(Boolean.TRUE.equals(redisTemplate.hasKey(blackListKey))) {
            return ValidateResponse.invalid();
        }

        var claims = jwtService.validateAndParse(token);
        String type = claims.get("type", String.class);

        if ("ADMIN".equals(type)) {
           return new ValidateResponse(
                   true,
                   UUID.fromString(claims.getSubject()),
                   null,
                   claims.get("role", String.class),
                   "ADMIN"
           ) ;
        }

        return new ValidateResponse(
                true,
                UUID.fromString(claims.getSubject()),
                UUID.fromString(claims.get("tenantId", String.class)),
                claims.get("role", String.class),
                "USER"
        );
    }

    private AuthResponse buildAuthResponse(User user) {
        String accessToken = jwtService.generateAccessToken(
                user.getId(), user.getTenantId(), user.getEmail(), user.getRole()
        );

        String rawRefresh = generateSecureToken();
        RefreshToken refreshToken = RefreshToken.builder()
                .user(user)
                .tokenHash(hash(rawRefresh)) // se guarda el hash; refresh() busca por hash (BUG-AUTH-01)
                .expiresAt(OffsetDateTime.now().plusSeconds(refreshExpirationSeconds))
                .revoked(false)
                .build();
        refreshTokenRepository.save(refreshToken);
        return new AuthResponse(accessToken, rawRefresh);
    }

    private String generateSecureToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        } catch (Exception e) {
            throw new RuntimeException("Hashing failed", e);
        }
    }

}
