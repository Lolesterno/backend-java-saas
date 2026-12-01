package com.platform.customer.config;

import com.platform.shared.error.ApiExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Respuestas de error RFC 7807 comunes a todos los servicios (ver {@link ApiExceptionHandler}). */
@RestControllerAdvice
public class GlobalExceptionHandler extends ApiExceptionHandler {
}
