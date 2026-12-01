package com.platform.shared.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Traduce excepciones a respuestas RFC 7807 ({@code application/problem+json}).
 * Cada servicio servlet lo activa con una subclase anotada con {@code @RestControllerAdvice}.
 *
 * <ul>
 *   <li>{@link ApiException} y subclases: su código y su mensaje.</li>
 *   <li>{@link IllegalArgumentException}: 400 con el mensaje.</li>
 *   <li>Validación de {@code @Valid}: 400 con el detalle por campo en {@code errors}.</li>
 *   <li>Excepciones estándar de Spring MVC (cabecera que falta, JSON mal formado, 405...): su código habitual.</li>
 *   <li>Excepciones de Spring Security: se relanzan para que las gestione su filtro (401/403).</li>
 *   <li>Cualquier otra: 500 con un mensaje genérico; el detalle solo va al log.</li>
 * </ul>
 */
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    static final String GENERIC_ERROR = "Internal server error";

    private static final String SECURITY_ACCESS_DENIED = "org.springframework.security.access.AccessDeniedException";
    private static final String SECURITY_AUTHENTICATION = "org.springframework.security.core.AuthenticationException";

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> handleApiException(ApiException ex, HttpServletRequest request) {
        if (ex.getStatus() >= 500) {
            log.error("{} {} -> {}", request.getMethod(), request.getRequestURI(), ex.getStatus(), ex);
        }
        return problem(HttpStatus.valueOf(ex.getStatus()), ex.getMessage(), request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ProblemDetail> handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handleResponseStatus(ResponseStatusException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        return problem(status, ex.getReason() != null ? ex.getReason() : status.getReasonPhrase(), request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) throws Exception {
        if (isSecurityException(ex)) {
            throw ex;
        }
        log.error("Unhandled error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, GENERIC_ERROR, request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation failed");
        body.setProperty("errors", errors);
        return ResponseEntity.badRequest().headers(headers).body(body);
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail, HttpServletRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
        body.setInstance(URI.create(request.getRequestURI()));
        return ResponseEntity.status(status).body(body);
    }

    /** Spring Security es opcional en los servicios, así que se detecta por nombre de clase. */
    static boolean isSecurityException(Throwable ex) {
        for (Class<?> c = ex.getClass(); c != null; c = c.getSuperclass()) {
            String name = c.getName();
            if (name.equals(SECURITY_ACCESS_DENIED) || name.equals(SECURITY_AUTHENTICATION)) {
                return true;
            }
        }
        return false;
    }
}
