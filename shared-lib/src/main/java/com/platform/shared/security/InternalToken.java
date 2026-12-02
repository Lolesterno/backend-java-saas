package com.platform.shared.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Secreto compartido entre el gateway y los servicios internos.
 * El gateway (y admin-service en sus llamadas directas) lo envía en {@link #HEADER};
 * los servicios rechazan cualquier petición que no lo traiga, así que las cabeceras de
 * identidad ({@code X-Tenant-Id}, {@code X-User-*}) solo pueden venir del gateway.
 */

public final class InternalToken {
    public static final String HEADER = "X-Internal-Token";
    public static final String PROPERTY = "platform.security.internal-token";

    private InternalToken() {}

    /** Comparación en tiempo constante. Un esperado vacío nunca coincide. */
    public static boolean matches(String expected, String actual) {
        if (expected == null || expected.isBlank() || actual == null) {
            return false;
        }

        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }
}
