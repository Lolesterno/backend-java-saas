package com.platform.shared.error;

/**
 * Error de negocio con un código HTTP asociado. El mensaje se devuelve al cliente,
 * así que no debe contener datos internos.
 */
public class ApiException extends RuntimeException {

    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public ApiException(int status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
