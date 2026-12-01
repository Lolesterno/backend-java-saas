package com.platform.shared.error;

/** Falló un servicio externo del que depende la operación, p. ej. Stripe (502). */
public class UpstreamServiceException extends ApiException {
    public UpstreamServiceException(String message, Throwable cause) {
        super(502, message, cause);
    }
}
