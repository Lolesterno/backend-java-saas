package com.platform.auth.config;

import com.platform.shared.tenant.TenantIds;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Slf4j
@Component
public class TenantInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String tenantId = request.getHeader("X-Tenant-Id");
        if (tenantId != null && !tenantId.isBlank() && !TenantIds.isValid(tenantId)) {
            // Evita inyección SQL vía search_path / nombres de schema (BUG-SEC-01)
            log.warn("Rejected request with invalid X-Tenant-Id");
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        log.info("TenantInterceptor - X-Tenant-Id: {}", tenantId);

        if (tenantId != null && !tenantId.isBlank()) {
            String schema = TenantContext.buildSchemaName(tenantId);
            TenantContext.setSchema(schema);
            log.debug("Tenant schema set to: {}", schema);
        } else {
            TenantContext.setSchema("public");
            log.info("TenantInterceptor - no tenant, using public");
        }

        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        TenantContext.clear();
    }
}
