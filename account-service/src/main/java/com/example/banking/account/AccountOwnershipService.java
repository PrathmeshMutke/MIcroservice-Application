package com.example.banking.account;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountOwnershipService {
    private final CustomerServiceClient customers;

    public AccountOwnershipService(CustomerServiceClient customers) {
        this.customers = customers;
    }

    public void requireCustomerOwner(UUID customerId, Jwt jwt) {
        resolveCustomerOwner(customerId, jwt);
    }

    public String resolveCustomerOwner(UUID customerId, Jwt jwt) {
        String ownerSubject = customers.ownerSubject(customerId);
        if (!isAdmin(jwt) && !ownerSubject.equals(jwt.getSubject())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer not found");
        }
        return ownerSubject;
    }

    public void requireAccountOwner(Account account, Jwt jwt) {
        if (!isAdmin(jwt) && !account.getOwnerSubject().equals(jwt.getSubject())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found");
        }
    }

    public boolean isAdmin(Jwt jwt) {
        Object realmAccess = jwt.getClaims().get("realm_access");
        return realmAccess instanceof java.util.Map<?, ?> claims
                && claims.get("roles") instanceof java.util.Collection<?> roles
                && roles.contains("BANKING_ADMIN");
    }
}
