package com.platform.shared.error;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ApiExceptionHandlerTest {

    @RestControllerAdvice
    static class Advice extends ApiExceptionHandler {
    }

    record Body(@NotBlank(message = "name is required") String name, @NotBlank String email) {
    }

    /** Excepción con el mismo nombre que la de Spring Security, sin depender de ella. */
    static class FakeSecurityException extends RuntimeException {
    }

    @RestController
    static class TestController {
        @GetMapping("/not-found") void notFound() { throw new NotFoundException("Vehicle not found: 42"); }
        @GetMapping("/conflict") void conflict() { throw new ConflictException("Email already registered"); }
        @GetMapping("/unauthorized") void unauthorized() { throw new UnauthorizedException("Invalid refresh token"); }
        @GetMapping("/upstream") void upstream() { throw new UpstreamServiceException("Stripe unavailable", new RuntimeException("timeout")); }
        @GetMapping("/bad-argument") void badArgument() { throw new IllegalArgumentException("Invalid status transition"); }
        @GetMapping("/status") void status() { throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Platform admin required"); }
        @GetMapping("/status-no-reason") void statusNoReason() { throw new ResponseStatusException(HttpStatus.FORBIDDEN); }
        @GetMapping("/boom") void boom() { throw new RuntimeException("password=hunter2 at db-host:5432"); }
        @GetMapping("/state") void state() { throw new IllegalStateException("Corrupted record"); }
        @GetMapping("/header") String header(@RequestHeader("X-Tenant-Id") String tenant) { return tenant; }
        @GetMapping("/typed/{id}") String typed(@PathVariable java.util.UUID id) { return id.toString(); }
        @PostMapping("/validated") void validated(@Valid @RequestBody Body body) { }
    }

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new Advice())
                .build();
    }

    @Test
    void notFound_returns404WithMessage() throws Exception {
        mockMvc.perform(get("/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.detail").value("Vehicle not found: 42"))
                .andExpect(jsonPath("$.instance").value("/not-found"));
    }

    @Test
    void conflict_returns409() throws Exception {
        mockMvc.perform(get("/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Email already registered"));
    }

    @Test
    void unauthorized_returns401() throws Exception {
        mockMvc.perform(get("/unauthorized"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid refresh token"));
    }

    @Test
    void upstream_returns502WithoutCauseDetails() throws Exception {
        mockMvc.perform(get("/upstream"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("Stripe unavailable"))
                .andExpect(content().string(not(containsString("timeout"))));
    }

    @Test
    void illegalArgument_returns400WithMessage() throws Exception {
        mockMvc.perform(get("/bad-argument"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid status transition"));
    }

    @Test
    void responseStatusException_keepsStatusAndReason() throws Exception {
        mockMvc.perform(get("/status"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Platform admin required"));
        mockMvc.perform(get("/status-no-reason"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Forbidden"));
    }

    @Test
    void unexpectedException_returns500WithoutLeakingInternals() throws Exception {
        mockMvc.perform(get("/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value(ApiExceptionHandler.GENERIC_ERROR))
                .andExpect(content().string(not(containsString("hunter2"))));
        mockMvc.perform(get("/state"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().string(not(containsString("Corrupted"))));
    }

    @Test
    void validationErrors_return400WithFieldDetails() throws Exception {
        mockMvc.perform(post("/validated").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors.name").value("name is required"))
                .andExpect(jsonPath("$.errors.email").exists());
    }

    @Test
    void malformedJson_returns400() throws Exception {
        mockMvc.perform(post("/validated").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void missingHeader_returns400() throws Exception {
        mockMvc.perform(get("/header"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void wrongPathVariableType_returns400() throws Exception {
        mockMvc.perform(get("/typed/not-a-uuid"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unsupportedMethod_returns405() throws Exception {
        mockMvc.perform(post("/not-found"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void securityExceptionsAreDetectedByName() {
        assertThat(ApiExceptionHandler.isSecurityException(new RuntimeException())).isFalse();
        assertThat(ApiExceptionHandler.isSecurityException(new FakeSecurityException())).isFalse();
    }
}
