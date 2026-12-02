package com.platform.shared.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * Rechaza con 401 las peticiones que no traen {@link InternalToken#HEADER} correcto.
 * Solo quedan libres los health checks de Docker/Kubernetes.
 */
public class InternalTokenFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(InternalTokenFilter.class);

    static final Set<String> OPEN_PATHS = Set.of("/actuator/health", "actuator/info");

    private final String expectedToken;

    public InternalTokenFilter(String expectedToken) {
        this.expectedToken = expectedToken;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return OPEN_PATHS.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        if (InternalToken.matches(expectedToken, request.getHeader((InternalToken.HEADER)))) {
            filterChain.doFilter(request, response);
            return;
        }

        log.warn("Rejected request without valid internal token: {} {}", request.getMethod(), request.getRequestURI());

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"Direct access is not allowed\"}");
    }
}
