package com.platform.shared.security;

import com.platform.shared.error.ForbiddenException;
import com.platform.shared.error.UnauthorizedException;
import com.platform.shared.tenant.TenantIds;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Set;
import java.util.UUID;

/**
 * Identidad de quien llama, tal como la fija el gateway a partir del token validado.
 * Solo es fiable si el servicio exige {@link InternalToken}.
 *
 * @param type     USER, ADMIN (admin de plataforma) o API_KEY
 * @param tenantId tenant del token; null para admins de plataforma
 * @param role     rol dentro del tenant (OWNER, ADMIN, MEMBER...)
 */
public record Caller(String userId, String tenantId, String role, String type) {

    public static final String USER_ID = "X-User-Id";
    public static final String USER_ROLE = "X-User-Role";
    public static final String USER_TYPE = "X-User-Type";

    public static final String PLATFORM_ADMIN = "ADMIN";

    /** Roles de tenant que pueden cambiar configuración, miembros o plan. */
    public static final Set<String> TENANT_MANAGERS = Set.of("OWNER", "ADMIN");

    public static Caller from(HttpServletRequest request) {
        return new Caller(
                request.getHeader(USER_ID),
                request.getHeader(TenantIds.HEADER),
                request.getHeader(USER_ROLE),
                request.getHeader(USER_TYPE)
        );
    }

    /** Identidad de la petición HTTP en curso. */
    public static Caller current() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
            throw new IllegalStateException(" no HTTP request bound to this thread");
        }
        return from(attrs.getRequest());
    }

    public boolean isPlatformAdmin() {
        return PLATFORM_ADMIN.equals(type);
    }

    public Caller requirePlatformAdmin() {
        if (!isPlatformAdmin()) {
            throw new ForbiddenException("Platform admin required");
        }
        return this;
    }

    /** Admin de plataforma, o cualquier identidad del propio tenant. */
    public Caller requireTenantAccess(UUID targetTenant) {
        if (isPlatformAdmin()) {
            return this;
        }
        if (!TenantIds.isValid(tenantId)) {
            throw new UnauthorizedException("Missing tenant identity");
        }
        if (!UUID.fromString(tenantId).equals(targetTenant)) {
            throw new ForbiddenException("Access to another tenant is not allowed");
        }
        return this;
    }

    /** Admin de plataforma, o un OWNER/ADMIN del propio tenant. */
    public Caller requireTenantManager(UUID targetTenant) {
        requireTenantAccess(targetTenant);
        if (!isPlatformAdmin() && (role == null || !TENANT_MANAGERS.contains(role))) {
            throw new ForbiddenException("Tenant owner or admin role required");
        }
        return this;
    }
}
