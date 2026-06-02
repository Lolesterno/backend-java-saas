package com.platform.auth.config;

import com.platform.auth.repository.AdminUserRepository;
import com.platform.auth.service.JwtService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final AdminUserRepository adminUserRepository;
    private final StringRedisTemplate redisTemplate;

    private static final List<String> SKIP_PATHS = List.of(
         "/auth/login",
         "auth/register",
         "auth/refresh",
         "auth/validate",
         "admin/auth/login",
         "/actuator"
    );

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String authHeader =request.getHeader("Authorization");

        log.info("JwtAuthFilter - path: {}, authHeader presente: {}",
                request.getRequestURI(), authHeader != null);

        if(authHeader == null || !authHeader.startsWith("Bearer ")) {
            log.warn("JwtAuthFilter - Sin Bearer token, continuando sin autenticar");

            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(7);
        log.info("JwtAuthFilter - Token extraido (primeros 20 chars): [{}]",
                token.length() > 20 ? token.substring(0, 20) : token);

        if(redisTemplate.hasKey("blacklist:" + token)) {
            log.warn("JwtAuthFilter - Token en blacklist");
            filterChain.doFilter(request, response);
            return;
        }

        if(!jwtService.isValid(token)) {
            log.warn("JwtAuthFilter - Token invalido");
            filterChain.doFilter(request, response);
            return;
        }

        Claims claims = jwtService.validateAndParse(token);
        String email = claims.get("email", String.class);
        String type = claims.get("type", String.class);

        UserDetails userDetails;

        if ("ADMIN".equals(type)) {
            userDetails = adminUserRepository.findByEmailAndActiveTrue(email)
                    .orElseThrow(() -> new UsernameNotFoundException("Admin not found: " + email));
        } else {
            userDetails = userDetailsService.loadUserByUsername(email);
        }

        log.info("JwtAuthFilter - Token valido para email: {}", email);

        if(email != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            var auth = new UsernamePasswordAuthenticationToken(
                    userDetails,
                    null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + claims.get("role", String.class)))
            );
            auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(auth);
            log.info("JwtAuthFilter - Autenticacion establecida para: {}", email);
        }



        filterChain.doFilter(request, response);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return SKIP_PATHS.stream().anyMatch(path::startsWith);
    }

}
