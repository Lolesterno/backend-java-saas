package com.platform.customer.service;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.NotFoundException;

import com.platform.customer.config.TenantContext;
import com.platform.customer.domain.Customer;
import com.platform.customer.dto.CreateCustomerRequest;
import com.platform.customer.dto.CustomerResponse;
import com.platform.customer.dto.UpdateCustomerRequest;
import com.platform.customer.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerService {

    private final CustomerRepository customerRepository;

    public List<CustomerResponse> list() {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return customerRepository
                .findAllByTenantIdAndActiveTrueOrderByCreatedAtDesc(tenantId)
                .stream().map(this::toResponse).toList();
    }

    public List<CustomerResponse> search(String query) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return customerRepository
                .search(tenantId, query)
                .stream().map(this::toResponse).toList();
    }

    public CustomerResponse getById(UUID id) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return customerRepository.findByIdAndTenantId(id, tenantId)
                .map(this::toResponse)
                .orElseThrow(() -> new NotFoundException("Customer not found: " + id));
    }

    @Transactional
    public CustomerResponse create(CreateCustomerRequest request) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());

        if (customerRepository.existsByEmailAndTenantId(request.email(), tenantId)) {
            throw new ConflictException("Email already registered: " + request.email());
        }

        if (customerRepository.existsByDocumentNumberAndTenantId(request.documentNumber(), tenantId)) {
            throw new ConflictException("Document already registered: " + request.documentNumber());
        }

        Customer customer = Customer.builder()
                .tenantId(tenantId)
                .firstName(request.firstName())
                .lastName(request.lastName())
                .email(request.email())
                .phone(request.phone())
                .documentType(request.documentType() != null ? request.documentType() : "CC")
                .documentNumber(request.documentNumber())
                .licenseNumber(request.licenseNumber())
                .licenseExpiry(request.licenseExpiry())
                .address(request.address())
                .notes(request.notes())
                .build();

        customerRepository.save(customer);
        log.info("Customer created: {} {} - Tenant: {}", customer.getFirstName(), customer.getLastName(), tenantId);
        return toResponse(customer);
    }

    @Transactional
    public CustomerResponse update(UUID id, UpdateCustomerRequest request) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        Customer customer = customerRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Customer not found: " + id));

        if (request.firstName() != null) customer.setFirstName(request.firstName());
        if (request.lastName() != null) customer.setLastName(request.lastName());
        if (request.phone() != null) customer.setPhone(request.phone());
        if (request.licenseNumber() != null) customer.setLicenseNumber(request.licenseNumber());
        if (request.licenseExpiry() != null) customer.setLicenseExpiry(request.licenseExpiry());
        if (request.licenseVerified() != null) customer.setLicenseVerified(request.licenseVerified());
        if (request.address() != null) customer.setAddress(request.address());
        if (request.notes() != null) customer.setNotes(request.notes());

        customerRepository.save(customer);
        return toResponse(customer);
    }

    @Transactional
    public void verifyLicense(UUID id) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        Customer customer = customerRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Customer not found: " + id));

        customer.setLicenseVerified(true);
        customerRepository.save(customer);
        log.info("License verified for customer: {}", id);
    }

    @Transactional
    public void delete(UUID id) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        Customer customer = customerRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Customer not found" + id));

        customer.setActive(false);
        customerRepository.save(customer);
    }

    public long count() {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        return customerRepository.countByTenantId(tenantId);
    }

    private CustomerResponse toResponse(Customer c) {
        return new CustomerResponse(
                c.getId(), c.getFirstName(), c.getLastName(),
                c.getFirstName() + " " + c.getLastName(),
                c.getEmail(), c.getPhone(), c.getDocumentType(),
                c.getDocumentNumber(), c.getLicenseNumber(), c.getLicenseExpiry(),
                c.isLicenseVerified(), c.getAddress(), c.getNotes(), c.isActive(),
                c.getCreatedAt()
        );
    }
}
