package com.platform.customer.controller;

import com.platform.shared.error.NotFoundException;

import com.platform.customer.config.TenantContext;
import com.platform.customer.config.TenantInterceptor;
import com.platform.customer.dto.CustomerResponse;
import com.platform.customer.service.CustomerService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CustomerController.class)
class CustomerControllerTest {

    @Autowired MockMvc mockMvc;
    @MockBean CustomerService customerService;

    private final String tenantId = UUID.randomUUID().toString();
    private final UUID customerId = UUID.randomUUID();

    private static final String VALID = """
            {"firstName":"Ana","lastName":"Gómez","email":"ana@mail.com","phone":"300","documentNumber":"123"}
            """;

    private CustomerResponse customer() {
        return new CustomerResponse(customerId, "Ana", "Gómez", "Ana Gómez", "ana@mail.com", "300", "CC", "123",
                null, null, false, null, null, true, null);
    }

    @Test
    void list_usesTenantFromHeader() throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();
        when(customerService.list()).thenAnswer(inv -> {
            seen.set(TenantContext.getTenantId());
            return List.of(customer());
        });

        mockMvc.perform(get("/customers").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].fullName").value("Ana Gómez"));

        assertThat(seen.get()).isEqualTo(tenantId);
    }

    @Test
    @DisplayName("BUG-CUS-01: GET /customers?search= usa la búsqueda")
    void list_withSearch_usesSearch() throws Exception {
        when(customerService.search("ana")).thenReturn(List.of(customer()));

        mockMvc.perform(get("/customers").param("search", "ana").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk());

        verify(customerService).search("ana");
        verify(customerService, never()).list();
    }

    @Test
    void list_withBlankSearch_listsAll() throws Exception {
        mockMvc.perform(get("/customers").param("search", "  ").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk());

        verify(customerService).list();
        verify(customerService, never()).search(any());
    }

    @Test
    void invalidTenantHeader_returns400WithoutReachingService() throws Exception {
        mockMvc.perform(get("/customers").header("X-Tenant-Id", "x'; DROP TABLE customers; --"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(customerService);
    }

    @Test
    void getById() throws Exception {
        when(customerService.getById(customerId)).thenReturn(customer());

        mockMvc.perform(get("/customers/{id}", customerId).header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ana@mail.com"));
    }

    @Test
    void create_valid() throws Exception {
        when(customerService.create(any())).thenReturn(customer());

        mockMvc.perform(post("/customers").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(customerId.toString()));
    }

    @Test
    void create_invalidEmail_returns400() throws Exception {
        mockMvc.perform(post("/customers").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID.replace("ana@mail.com", "ana")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(customerService);
    }

    @Test
    void create_missingDocument_returns400() throws Exception {
        mockMvc.perform(post("/customers").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Ana\",\"lastName\":\"G\",\"email\":\"a@b.com\",\"phone\":\"3\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void update_verify_delete_count() throws Exception {
        when(customerService.update(eq(customerId), any())).thenReturn(customer());
        when(customerService.count()).thenReturn(4L);

        mockMvc.perform(put("/customers/{id}", customerId).header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"311\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/customers/{id}/verify-license", customerId).header("X-Tenant-Id", tenantId))
                .andExpect(status().isNoContent());
        verify(customerService).verifyLicense(customerId);

        mockMvc.perform(delete("/customers/{id}", customerId).header("X-Tenant-Id", tenantId))
                .andExpect(status().isNoContent());
        verify(customerService).delete(customerId);

        mockMvc.perform(get("/customers/count").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(content().string("4"));
    }

    @Test
    void interceptor_clearsContextAfterRequest() {
        TenantInterceptor interceptor = new TenantInterceptor();
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Tenant-Id", "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

        interceptor.preHandle(req, new MockHttpServletResponse(), new Object());
        assertThat(TenantContext.getSchema()).isEqualTo("tenant_aaaaaaaa_bbbb_cccc_dddd_eeeeeeeeeeee");

        interceptor.afterCompletion(req, new MockHttpServletResponse(), new Object(), null);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    // --- BUG-GEN-01: respuestas de error (ProblemDetail) ---

    @Test
    void deleteUnknownCustomer_returns404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new NotFoundException("Customer not found: " + id)).when(customerService).delete(id);

        mockMvc.perform(delete("/customers/{id}", id).header("X-Tenant-Id", tenantId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Customer not found: " + id));
    }

    @Test
    void unexpectedError_returns500WithoutInternals() throws Exception {
        when(customerService.count()).thenThrow(new RuntimeException("relation tenant_x.customers does not exist"));

        mockMvc.perform(get("/customers/count").header("X-Tenant-Id", tenantId))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Internal server error"));
    }
}
