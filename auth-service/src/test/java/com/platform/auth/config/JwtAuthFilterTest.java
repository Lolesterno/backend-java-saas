package com.platform.auth.config;

import com.platform.auth.domain.AdminUser;
import com.platform.auth.domain.User;
import com.platform.auth.repository.AdminUserRepository;
import com.platform.auth.service.JwtService;
import com.platform.auth.service.JwtServiceTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JwtAuthFilterTest {

    @Mock UserDetailsService userDetailsService;
    @Mock AdminUserRepository adminUserRepository;
    @Mock StringRedisTemplate redisTemplate;

    private JwtService jwtService;
    private JwtAuthFilter filter;
    private MockFilterChain chain;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(JwtServiceTest.SECRET, 900);
        filter = new JwtAuthFilter(jwtService, userDetailsService, adminUserRepository, redisTemplate);
        chain = new MockFilterChain();
        when(redisTemplate.hasKey(anyString())).thenReturn(false);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest request(String path, String authHeader) {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", path);
        req.setServletPath(path);
        if (authHeader != null) req.addHeader("Authorization", authHeader);
        return req;
    }

    private Authentication currentAuth() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    @Test
    void withoutAuthorizationHeader_continuesUnauthenticated() throws Exception {
        filter.doFilter(request("/auth/apikeys/list", null), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(currentAuth()).isNull();
    }

    @Test
    void nonBearerHeader_continuesUnauthenticated() throws Exception {
        filter.doFilter(request("/auth/apikeys/list", "Basic abc"), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(currentAuth()).isNull();
    }

    @Test
    void blacklistedToken_isNotAuthenticated() throws Exception {
        String token = jwtService.generateAccessToken(UUID.randomUUID(), UUID.randomUUID(), "a@b.com", "OWNER");
        when(redisTemplate.hasKey("blacklist:" + token)).thenReturn(true);

        filter.doFilter(request("/auth/apikeys/list", "Bearer " + token), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(currentAuth()).isNull();
        verifyNoInteractions(userDetailsService);
    }

    @Test
    void invalidToken_isNotAuthenticated() throws Exception {
        filter.doFilter(request("/auth/apikeys/list", "Bearer garbage"), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(currentAuth()).isNull();
    }

    @Test
    @DisplayName("Token de usuario válido autentica con el rol del token")
    void validUserToken_authenticatesWithRoleFromToken() throws Exception {
        User user = User.builder().id(UUID.randomUUID()).email("a@b.com").role("OWNER").active(true).build();
        when(userDetailsService.loadUserByUsername("a@b.com")).thenReturn(user);
        String token = jwtService.generateAccessToken(user.getId(), UUID.randomUUID(), "a@b.com", "OWNER");

        filter.doFilter(request("/auth/apikeys/list", "Bearer " + token), new MockHttpServletResponse(), chain);

        assertThat(currentAuth()).isNotNull();
        assertThat(currentAuth().getPrincipal()).isSameAs(user);
        assertThat(currentAuth().getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_OWNER"); // un usuario de tenant nunca recibe PLATFORM_ADMIN
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void validAdminToken_loadsPrincipalFromAdminRepository() throws Exception {
        AdminUser admin = AdminUser.builder().id(UUID.randomUUID()).email("root@platform.com")
                .name("Root").role("SUPER_ADMIN").active(true).build();
        when(adminUserRepository.findByEmailAndActiveTrue("root@platform.com")).thenReturn(Optional.of(admin));
        String token = jwtService.generateAdminToken(admin.getId(), admin.getEmail(), "SUPER_ADMIN", "Root");

        filter.doFilter(request("/admin/auth/admins", "Bearer " + token), new MockHttpServletResponse(), chain);

        assertThat(currentAuth().getPrincipal()).isSameAs(admin);
        assertThat(currentAuth().getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_SUPER_ADMIN", SecurityConfig.PLATFORM_ADMIN);
        verifyNoInteractions(userDetailsService);
    }

    @Test
    @DisplayName("Admin desactivado con token aún vigente: la petición sigue sin autenticar (401 aguas abajo)")
    void adminTokenForInactiveAdmin_isNotAuthenticated() throws Exception {
        when(adminUserRepository.findByEmailAndActiveTrue(anyString())).thenReturn(Optional.empty());
        String token = jwtService.generateAdminToken(UUID.randomUUID(), "gone@platform.com", "ADMIN", "Gone");

        filter.doFilter(request("/admin/auth/admins", "Bearer " + token), new MockHttpServletResponse(), chain);

        assertThat(currentAuth()).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void deletedUserToken_isNotAuthenticated() throws Exception {
        when(userDetailsService.loadUserByUsername("gone@acme.com")).thenThrow(new UsernameNotFoundException("gone"));
        String token = jwtService.generateAccessToken(UUID.randomUUID(), UUID.randomUUID(), "gone@acme.com", "OWNER");

        filter.doFilter(request("/auth/apikeys/list", "Bearer " + token), new MockHttpServletResponse(), chain);

        assertThat(currentAuth()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/auth/login", "/actuator/health"})
    void publicPaths_areSkipped(String path) {
        assertThat(filter.shouldNotFilter(request(path, null))).isTrue();
    }

    @Test
    void protectedPath_isFiltered() {
        assertThat(filter.shouldNotFilter(request("/auth/apikeys/list", null))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/auth/register", "/auth/refresh", "/auth/validate", "/admin/auth/login"})
    void otherPublicPaths_areSkipped(String path) {
        assertThat(filter.shouldNotFilter(request(path, null))).isTrue();
    }
}
