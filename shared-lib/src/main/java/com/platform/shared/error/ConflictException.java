package com.platform.shared.error;

/** La operación choca con el estado actual: duplicados, transiciones no permitidas... (409). */
public class ConflictException extends ApiException {
    public ConflictException(String message) {
        super(409, message);
    }
}
