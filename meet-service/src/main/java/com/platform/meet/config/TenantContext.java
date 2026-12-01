package com.platform.meet.config;

import com.platform.shared.tenant.TenantIds;

public class TenantContext {

    private static final ThreadLocal<String> TENANT_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> SCHEMA = new ThreadLocal<>();

    public static void setTenantId(String tenantId) {
        String schema = TenantIds.schemaName(tenantId); // valida (UUID) antes de guardar nada
        TENANT_ID.set(tenantId);
        SCHEMA.set(schema);
    }

    public static String getTenantId() { return TENANT_ID.get(); }
    public static String getSchema() { return SCHEMA.get(); }

    public static void clear() {
        TENANT_ID.remove();
        SCHEMA.remove();
    }

    public static String buildSchema(String tenantId) {
        return TenantIds.schemaName(tenantId);
    }
}
