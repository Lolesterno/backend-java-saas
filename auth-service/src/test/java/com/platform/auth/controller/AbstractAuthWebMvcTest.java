package com.platform.auth.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.platform.auth.config.SecurityConfig;
import com.platform.auth.domain.AdminUser;
import com.platform.auth.domain.User;
import com.platform.auth.repository.AdminUserRepository;
import com.platform.auth.service.JwtService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * Base de los tests de capa web de auth-service.
 * Carga la SecurityConfig real; el JwtAuthFilter real se registra en el contexto,
 * por eso se mockean sus dependencias.
 */
@Import(SecurityConfig.class)
abstract class AbstractAuthWebMvcTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @MockBean
    protected JwtService jwtService;

    @MockBean
    protected UserDetailsService userDetailsService;

    @MockBean
    protected AdminUserRepository adminUserRepository;

    @MockBean
    protected StringRedisTemplate redisTemplate;

    @MockBean
    protected AuthenticationProvider authenticationProvider;

    protected static User user(UUID id, UUID tenantId) {
        return User.builder()
                .id(id)
                .tenantId(tenantId)
                .email("owner@acme.com")
                .password("hashed")
                .role("OWNER")
                .active(true)
                .build();
    }

    protected static RequestPostProcessor authenticatedAs(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
    }

    /** Admin de plataforma tal como lo autentica JwtAuthFilter (ROLE_<rol> + PLATFORM_ADMIN). */
    protected static RequestPostProcessor authenticatedAsPlatformAdmin(AdminUser admin) {
        return authentication(new UsernamePasswordAuthenticationToken(admin, null, List.of(
                new SimpleGrantedAuthority("ROLE_" + admin.getRole()),
                new SimpleGrantedAuthority(SecurityConfig.PLATFORM_ADMIN))));
    }

    protected static AdminUser platformAdmin(String role) {
        return AdminUser.builder().id(UUID.randomUUID()).name("Root").email("root@platform.com")
                .password("x").role(role).active(true).build();
    }

    protected String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
