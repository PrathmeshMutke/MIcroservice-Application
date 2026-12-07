package com.example.banking.customer;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {
    boolean existsByEmailIgnoreCase(String email);
    java.util.Optional<Customer> findByIdAndOwnerSubject(UUID id, String ownerSubject);
}
