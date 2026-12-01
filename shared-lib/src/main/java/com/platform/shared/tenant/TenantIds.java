package com.platform.shared.tenant;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Validación del identificador de tenant y construcción del nombre de schema.
 * <p>
 * El tenant id llega en la cabecera {@code X-Tenant-Id} y termina concatenado en SQL
 * ({@code SET search_path TO ...}, {@code INSERT INTO <schema>.transactions}). Solo se aceptan
 * UUID canónicos para que nunca pueda inyectarse SQL a través de esa cabecera.
 */
public final class TenantIds {

    public static final String HEADER = "X-Tenant-Id";

    private static final Pattern CANONICAL_UUID =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private TenantIds() {
    }

    public static boolean isValid(String tenantId) {
        return tenantId != null && CANONICAL_UUID.matcher(tenantId).matches();
    }

    /** Devuelve el tenant id o lanza {@link IllegalArgumentException} si no es un UUID canónico. */
    public static String requireValid(String tenantId) {
        if (!isValid(tenantId)) {
            throw new IllegalArgumentException("Invalid tenant id: must be a UUID");
        }
        return tenantId;
    }

    /** {@code tenant_<uuid con guiones bajos>}, siempre en minúsculas. */
    public static String schemaName(String tenantId) {
        return "tenant_" + requireValid(tenantId).toLowerCase(Locale.ROOT).replace('-', '_');
    }
}
