package com.platform.shared.error;

/** El recurso pedido no existe (404). */
public class NotFoundException extends ApiException {
    public NotFoundException(String message) {
        super(404, message);
    }
}
