package com.platform.shared.error;

/** Credenciales o tokens no válidos (401). */
public class UnauthorizedException extends ApiException {
    public UnauthorizedException(String message) {
        super(401, message);
    }
}
