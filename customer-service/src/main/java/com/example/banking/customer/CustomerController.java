package com.example.banking.customer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {
    private final CustomerRepository customers;

    public CustomerController(CustomerRepository customers) {
        this.customers = customers;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @CacheEvict(cacheNames = "customer-by-id", allEntries = true)
    public CustomerResponse create(@Valid @RequestBody CreateCustomerRequest request,
                                   @AuthenticationPrincipal Jwt jwt) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (customers.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        Customer customer = customers.save(new Customer(
            request.fullName().trim(), normalizedEmail, request.phoneNumber().trim(),
            jwt.getSubject()));
        return CustomerResponse.from(customer);
    }

    @GetMapping("/{id}")
    @Cacheable(cacheNames = "customer-by-id", key = "#id + ':' + #jwt.subject")
    public CustomerResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        var customer = isAdmin(jwt)
                ? customers.findById(id)
                : customers.findByIdAndOwnerSubject(id, jwt.getSubject());
        return customer.map(CustomerResponse::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer not found"));
    }

    @GetMapping("/internal/{id}/owner")
    @PreAuthorize("hasRole('BANKING_SERVICE')")
    public OwnerResponse owner(@PathVariable UUID id) {
        Customer customer = customers.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer not found"));
        return new OwnerResponse(customer.getOwnerSubject());
    }

    private boolean isAdmin(Jwt jwt) {
        Object realmAccess = jwt.getClaims().get("realm_access");
        return realmAccess instanceof java.util.Map<?, ?> claims
                && claims.get("roles") instanceof java.util.Collection<?> roles
                && roles.contains("BANKING_ADMIN");
    }

    public record CreateCustomerRequest(
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 30) String phoneNumber) {}

    public record CustomerResponse(UUID id, String fullName, String email, String phoneNumber, Instant createdAt) {
        static CustomerResponse from(Customer customer) {
            return new CustomerResponse(customer.getId(), customer.getFullName(), customer.getEmail(),
                    customer.getPhoneNumber(), customer.getCreatedAt());
        }
    }

    public record OwnerResponse(String ownerSubject) {}
}
