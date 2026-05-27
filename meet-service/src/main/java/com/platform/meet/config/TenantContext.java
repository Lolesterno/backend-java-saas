package com.platform.meet.config;

public class TenantContext {

    private static final ThreadLocal<String> TENANT_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> SCHEMA = new ThreadLocal<>();

    public static void setTenantId(String tenantId) {
        TENANT_ID.set(tenantId);
        SCHEMA.set("tenant_" + tenantId.replace("-", "_"));
    }

    public static String getTenantId() { return TENANT_ID.get(); }
    public static String getSchema() { return SCHEMA.get(); }

    public static void clear() {
        TENANT_ID.remove();
        SCHEMA.remove();
    }

    public static String buildSchema(String tenantId) {
        return "tenant_" + tenantId.replace("-", "_");
    }
}
