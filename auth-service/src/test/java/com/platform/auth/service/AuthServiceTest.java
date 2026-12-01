package com.platform.auth.service;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.UnauthorizedException;

import com.platform.auth.domain.RefreshToken;
import com.platform.auth.domain.User;
import com.platform.auth.dto.*;
import com.platform.auth.repository.RefreshTokenRepository;
import com.platform.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceTest {

    private static final long ACCESS_TTL = 900;
    private static final long REFRESH_TTL = 604800;

    @Mock UserRepository userRepository;
    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock AuthenticationManager authenticationManager;
    @Mock StringRedisTemplate redisTemplate;
    @Mock StreamOperations<String, Object, Object> streamOps;
    @Mock ValueOperations<String, String> valueOps;

    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(JwtServiceTest.SECRET, ACCESS_TTL);
        authService = new AuthService(userRepository, refreshTokenRepository, passwordEncoder,
                jwtService, authenticationManager, redisTemplate);
        ReflectionTestUtils.setField(authService, "refreshExpirationSeconds", REFRESH_TTL);
        ReflectionTestUtils.setField(authService, "accessExpirationSeconds", ACCESS_TTL);

        when(redisTemplate.opsForStream()).thenReturn(streamOps);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(refreshTokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private User existingUser() {
        return User.builder()
                .id(UUID.randomUUID())
                .tenantId(UUID.randomUUID())
                .email("owner@acme.com")
                .password("hashed")
                .role("OWNER")
                .active(true)
                .build();
    }

    @Nested
    class Register {

        @Test
        void rejectsDuplicatedEmail() {
            when(userRepository.existsByEmail("owner@acme.com")).thenReturn(true);

            assertThatThrownBy(() -> authService.register(new RegisterRequest("owner@acme.com", "supersecret")))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Email already registered");

            verify(userRepository, never()).save(any());
            verifyNoInteractions(streamOps);
        }

        @Test
        @DisplayName("Crea el usuario OWNER con password codificado, publica el evento y devuelve tokens")
        void createsOwnerPublishesEventAndReturnsTokens() {
            UUID generatedId = UUID.randomUUID();
            when(userRepository.existsByEmail(anyString())).thenReturn(false);
            when(passwordEncoder.encode("supersecret")).thenReturn("bcrypt-hash");
            when(userRepository.save(any(User.class))).thenAnswer(inv -> {
                User u = inv.getArgument(0);
                ReflectionTestUtils.setField(u, "id", generatedId);
                return u;
            });

            AuthResponse response = authService.register(new RegisterRequest("owner@acme.com", "supersecret"));

            ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
            verify(userRepository).save(userCaptor.capture());
            User saved = userCaptor.getValue();
            assertThat(saved.getEmail()).isEqualTo("owner@acme.com");
            assertThat(saved.getPassword()).isEqualTo("bcrypt-hash");
            assertThat(saved.getRole()).isEqualTo("OWNER");
            assertThat(saved.isActive()).isTrue();
            assertThat(saved.getTenantId()).isNotNull();

            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<String, String>> eventCaptor = ArgumentCaptor.forClass(Map.class);
            verify(streamOps).add(eq("stream:user:registered"), eventCaptor.capture());
            assertThat(eventCaptor.getValue())
                    .containsEntry("eventType", "USER_REGISTERED")
                    .containsEntry("userId", generatedId.toString())
                    .containsEntry("tenantId", saved.getTenantId().toString())
                    .containsEntry("email", "owner@acme.com");

            assertThat(jwtService.validateAndParse(response.accessToken()).getSubject())
                    .isEqualTo(generatedId.toString());
            assertThat(response.refreshToken()).isNotBlank();
            verify(refreshTokenRepository).save(any(RefreshToken.class));
        }
    }

    @Nested
    class Login {

        @Test
        void authenticatesAndReturnsTokensForUser() {
            User user = existingUser();
            when(userRepository.findByEmail("owner@acme.com")).thenReturn(Optional.of(user));

            AuthResponse response = authService.login(new LoginRequest("owner@acme.com", "pwd"));

            ArgumentCaptor<UsernamePasswordAuthenticationToken> authCaptor =
                    ArgumentCaptor.forClass(UsernamePasswordAuthenticationToken.class);
            verify(authenticationManager).authenticate(authCaptor.capture());
            assertThat(authCaptor.getValue().getPrincipal()).isEqualTo("owner@acme.com");
            assertThat(authCaptor.getValue().getCredentials()).isEqualTo("pwd");

            var claims = jwtService.validateAndParse(response.accessToken());
            assertThat(claims.get("tenantId", String.class)).isEqualTo(user.getTenantId().toString());
            assertThat(claims.get("role", String.class)).isEqualTo("OWNER");
        }

        @Test
        void badCredentialsPropagateAndNoTokenIsIssued() {
            when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("bad"));

            assertThatThrownBy(() -> authService.login(new LoginRequest("owner@acme.com", "wrong")))
                    .isInstanceOf(BadCredentialsException.class);

            verifyNoInteractions(refreshTokenRepository);
        }

        @Test
        void unknownUserAfterAuthenticationThrows() {
            when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> authService.login(new LoginRequest("ghost@acme.com", "pwd")))
                    .isInstanceOf(UsernameNotFoundException.class);
        }
    }

    @Nested
    class Refresh {

        @Test
        void unknownTokenIsRejected() {
            when(refreshTokenRepository.findByTokenHashAndRevokedFalse(anyString())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> authService.refresh(new RefreshRequest("raw")))
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessageContaining("Invalid refresh Token");
        }

        @Test
        void expiredTokenIsRejected() {
            RefreshToken expired = RefreshToken.builder()
                    .user(existingUser())
                    .tokenHash("h")
                    .expiresAt(OffsetDateTime.now().minusMinutes(1))
                    .build();
            when(refreshTokenRepository.findByTokenHashAndRevokedFalse(anyString())).thenReturn(Optional.of(expired));

            assertThatThrownBy(() -> authService.refresh(new RefreshRequest("raw")))
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessageContaining("Expired");
            assertThat(expired.isRevoked()).isFalse();
        }

        @Test
        @DisplayName("Un refresh válido revoca el token usado (rotación) y emite uno nuevo")
        void validTokenIsRotated() {
            User user = existingUser();
            RefreshToken stored = RefreshToken.builder()
                    .user(user)
                    .tokenHash("h")
                    .expiresAt(OffsetDateTime.now().plusDays(1))
                    .build();
            when(refreshTokenRepository.findByTokenHashAndRevokedFalse(anyString())).thenReturn(Optional.of(stored));

            AuthResponse response = authService.refresh(new RefreshRequest("raw"));

            assertThat(stored.isRevoked()).isTrue();
            assertThat(response.accessToken()).isNotBlank();
            assertThat(response.refreshToken()).isNotBlank().isNotEqualTo("raw");
            verify(refreshTokenRepository, times(2)).save(any(RefreshToken.class));
        }

        @Test
        void tokenIssuedAtLoginCanBeUsedToRefresh() {
            User user = existingUser();
            when(userRepository.findByEmail("owner@acme.com")).thenReturn(Optional.of(user));
            Map<String, RefreshToken> db = new HashMap<>();
            when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> {
                RefreshToken t = inv.getArgument(0);
                db.put(t.getTokenHash(), t);
                return t;
            });
            when(refreshTokenRepository.findByTokenHashAndRevokedFalse(anyString()))
                    .thenAnswer(inv -> Optional.ofNullable(db.get(inv.<String>getArgument(0))));

            AuthResponse login = authService.login(new LoginRequest("owner@acme.com", "pwd"));
            AuthResponse refreshed = authService.refresh(new RefreshRequest(login.refreshToken()));

            assertThat(refreshed.accessToken()).isNotBlank();
        }

        @Test
        void refreshTokenIsNotPersistedInPlainText() {
            User user = existingUser();
            when(userRepository.findByEmail("owner@acme.com")).thenReturn(Optional.of(user));

            AuthResponse login = authService.login(new LoginRequest("owner@acme.com", "pwd"));

            ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
            verify(refreshTokenRepository).save(captor.capture());
            assertThat(captor.getValue().getTokenHash()).isNotEqualTo(login.refreshToken());
        }
    }

    @Nested
    class Logout {

        @Test
        void blacklistsAccessTokenAndRevokesRefreshTokens() {
            UUID userId = UUID.randomUUID();

            authService.logout("access-token", userId);

            verify(valueOps).set("blacklist:access-token", "1", ACCESS_TTL, TimeUnit.SECONDS);
            verify(refreshTokenRepository).revokeAllByUserId(userId);
        }
    }

    @Nested
    class Validate {

        @Test
        void invalidTokenIsNotValid() {
            assertThat(authService.validate("garbage"))
                    .isEqualTo(ValidateResponse.invalid());
        }

        @Test
        void blacklistedTokenIsNotValid() {
            String token = jwtService.generateAccessToken(UUID.randomUUID(), UUID.randomUUID(), "a@b.com", "OWNER");
            when(redisTemplate.hasKey("blacklist:" + token)).thenReturn(true);

            assertThat(authService.validate(token).valid()).isFalse();
        }

        @Test
        void userTokenReturnsUserTenantAndRole() {
            UUID userId = UUID.randomUUID();
            UUID tenantId = UUID.randomUUID();
            String token = jwtService.generateAccessToken(userId, tenantId, "a@b.com", "OWNER");
            when(redisTemplate.hasKey(anyString())).thenReturn(false);

            assertThat(authService.validate(token))
                    .isEqualTo(new ValidateResponse(true, userId, tenantId, "OWNER", "USER"));
        }

        @Test
        void adminTokenReturnsNoTenant() {
            UUID adminId = UUID.randomUUID();
            String token = jwtService.generateAdminToken(adminId, "admin@platform.com", "SUPER_ADMIN", "Ada");
            when(redisTemplate.hasKey(anyString())).thenReturn(false);

            assertThat(authService.validate(token))
                    .isEqualTo(new ValidateResponse(true, adminId, null, "SUPER_ADMIN", "ADMIN"));
        }
    }
}
