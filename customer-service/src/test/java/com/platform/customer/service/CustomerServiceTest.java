package com.platform.customer.service;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.NotFoundException;

import com.platform.customer.config.TenantContext;
import com.platform.customer.domain.Customer;
import com.platform.customer.dto.CreateCustomerRequest;
import com.platform.customer.dto.CustomerResponse;
import com.platform.customer.dto.UpdateCustomerRequest;
import com.platform.customer.repository.CustomerRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CustomerServiceTest {

    @Mock CustomerRepository customerRepository;
    @InjectMocks CustomerService customerService;

    private final UUID tenantId = UUID.randomUUID();

    @BeforeEach
    void setTenant() {
        TenantContext.setTenantId(tenantId.toString());
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private Customer customer() {
        return Customer.builder().id(UUID.randomUUID()).tenantId(tenantId).firstName("Ana").lastName("Gómez")
                .email("ana@mail.com").phone("3001234567").documentType("CC").documentNumber("123")
                .active(true).build();
    }

    private CreateCustomerRequest createRequest(String documentType) {
        return new CreateCustomerRequest("Ana", "Gómez", "ana@mail.com", "3001234567", documentType, "123",
                "LIC-1", LocalDate.of(2030, 1, 1), "Calle 1", "VIP");
    }

    @Test
    void list_returnsActiveCustomersOfTenantWithFullName() {
        when(customerRepository.findAllByTenantIdAndActiveTrueOrderByCreatedAtDesc(tenantId)).thenReturn(List.of(customer()));

        List<CustomerResponse> result = customerService.list();

        assertThat(result).extracting(CustomerResponse::fullName).containsExactly("Ana Gómez");
    }

    @Test
    void search_delegatesToRepository() {
        when(customerRepository.search(tenantId, "ana")).thenReturn(List.of(customer()));

        assertThat(customerService.search("ana")).hasSize(1);
    }

    @Test
    void getById_isScopedToTenant() {
        Customer c = customer();
        when(customerRepository.findByIdAndTenantId(c.getId(), tenantId)).thenReturn(Optional.of(c));

        assertThat(customerService.getById(c.getId()).email()).isEqualTo("ana@mail.com");
    }

    @Test
    void getById_notFound() {
        when(customerRepository.findByIdAndTenantId(any(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.getById(UUID.randomUUID()))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void create_duplicatedEmail_isRejected() {
        when(customerRepository.existsByEmailAndTenantId("ana@mail.com", tenantId)).thenReturn(true);

        assertThatThrownBy(() -> customerService.create(createRequest(null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Email already registered");
        verify(customerRepository, never()).save(any());
    }

    @Test
    void create_duplicatedDocument_isRejected() {
        when(customerRepository.existsByDocumentNumberAndTenantId("123", tenantId)).thenReturn(true);

        assertThatThrownBy(() -> customerService.create(createRequest(null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Document already registered");
    }

    @Test
    void create_defaultsDocumentTypeToCC() {
        customerService.create(createRequest(null));

        ArgumentCaptor<Customer> captor = ArgumentCaptor.forClass(Customer.class);
        verify(customerRepository).save(captor.capture());
        Customer saved = captor.getValue();
        assertThat(saved.getDocumentType()).isEqualTo("CC");
        assertThat(saved.getTenantId()).isEqualTo(tenantId);
        assertThat(saved.getLicenseExpiry()).isEqualTo(LocalDate.of(2030, 1, 1));
    }

    @Test
    void create_keepsExplicitDocumentType() {
        assertThat(customerService.create(createRequest("PASSPORT")).documentType()).isEqualTo("PASSPORT");
    }

    @Test
    void update_onlyNonNullFields() {
        Customer c = customer();
        when(customerRepository.findByIdAndTenantId(c.getId(), tenantId)).thenReturn(Optional.of(c));

        CustomerResponse response = customerService.update(c.getId(),
                new UpdateCustomerRequest(null, "Pérez", "3109999999", null, null, true, null, null));

        assertThat(response.firstName()).isEqualTo("Ana");
        assertThat(response.lastName()).isEqualTo("Pérez");
        assertThat(response.phone()).isEqualTo("3109999999");
        assertThat(response.licenseVerified()).isTrue();
        verify(customerRepository).save(c);
    }

    @Test
    void verifyLicense_marksVerified() {
        Customer c = customer();
        when(customerRepository.findByIdAndTenantId(c.getId(), tenantId)).thenReturn(Optional.of(c));

        customerService.verifyLicense(c.getId());

        assertThat(c.isLicenseVerified()).isTrue();
    }

    @Test
    void delete_isSoftDelete() {
        Customer c = customer();
        when(customerRepository.findByIdAndTenantId(c.getId(), tenantId)).thenReturn(Optional.of(c));

        customerService.delete(c.getId());

        assertThat(c.isActive()).isFalse();
        verify(customerRepository, never()).delete(any());
    }

    @Test
    void delete_notFound() {
        when(customerRepository.findByIdAndTenantId(any(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.delete(UUID.randomUUID()))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void count() {
        when(customerRepository.countByTenantId(tenantId)).thenReturn(12L);

        assertThat(customerService.count()).isEqualTo(12L);
    }
}
