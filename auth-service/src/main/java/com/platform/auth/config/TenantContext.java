package com.platform.auth.config;

import com.platform.shared.tenant.TenantIds;

public class TenantContext {

    private static final ThreadLocal<String> CURRENT_SCHEMA = new ThreadLocal<>();

    public static void setSchema(String schema) {
        CURRENT_SCHEMA.set(schema);
    }

    public static String getSchema() {
        return CURRENT_SCHEMA.get();
    }

    public static void clear() {
        CURRENT_SCHEMA.remove();
    }

    public static String buildSchemaName(String tenantId) {
        return TenantIds.schemaName(tenantId);
    }

}
