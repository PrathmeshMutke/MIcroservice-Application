package com.example.banking.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
class AccountServiceIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> "http://test-issuer/realms/test");
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> "http://localhost:9999/jwks");
        registry.add("spring.security.oauth2.client.provider.keycloak.token-uri", () -> "http://localhost:9999/token");
    }

    @Autowired AccountService service;
    @Autowired AccountRepository accounts;
    @Autowired LedgerEntryRepository ledger;

    @Test
    void transferUpdatesBothBalancesAndPersistsBalancedLedgerEntries() {
        Account source = new Account(UUID.randomUUID(), "USD", "owner-a");
        source.credit(new BigDecimal("125.00"));
        Account destination = new Account(UUID.randomUUID(), "USD", "owner-b");
        accounts.save(source);
        accounts.save(destination);
        accounts.flush();

        service.applyTransfer(UUID.randomUUID(), source.getId(), destination.getId(),
                new BigDecimal("25.00"), "USD");

        assertEquals(0, new BigDecimal("100.00").compareTo(
            accounts.findById(source.getId()).orElseThrow().getBalance()));
        assertEquals(0, new BigDecimal("25.00").compareTo(
            accounts.findById(destination.getId()).orElseThrow().getBalance()));
        assertEquals(1, ledger.findByAccountIdOrderByCreatedAtDesc(source.getId()).size());
        assertEquals(1, ledger.findByAccountIdOrderByCreatedAtDesc(destination.getId()).size());
    }

    @Test
    void insufficientFundsLeavesBothAccountsAndLedgerUnchanged() {
        Account source = accounts.saveAndFlush(new Account(UUID.randomUUID(), "USD", "owner-a"));
        Account destination = accounts.saveAndFlush(new Account(UUID.randomUUID(), "USD", "owner-b"));

        assertThrows(ResponseStatusException.class, () -> service.applyTransfer(UUID.randomUUID(),
            source.getId(), destination.getId(), new BigDecimal("1.00"), "USD"));
        assertEquals(0, BigDecimal.ZERO.compareTo(accounts.findById(source.getId()).orElseThrow().getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(accounts.findById(destination.getId()).orElseThrow().getBalance()));
        assertEquals(0, ledger.findByAccountIdOrderByCreatedAtDesc(source.getId()).size());
        assertEquals(0, ledger.findByAccountIdOrderByCreatedAtDesc(destination.getId()).size());
    }

    @Test
    void transferReferenceMakesAccountApplicationIdempotent() {
        Account source = new Account(UUID.randomUUID(), "USD", "owner-a");
        source.credit(new BigDecimal("50.00"));
        source = accounts.saveAndFlush(source);
        Account destination = accounts.saveAndFlush(new Account(UUID.randomUUID(), "USD", "owner-b"));
        UUID reference = UUID.randomUUID();

        var first = service.applyTransfer(reference, source.getId(), destination.getId(),
                new BigDecimal("12.00"), "USD");
        var retry = service.applyTransfer(reference, source.getId(), destination.getId(),
                new BigDecimal("12.00"), "USD");

        assertFalse(first.replayed());
        assertTrue(retry.replayed());
        assertEquals(0, new BigDecimal("38.00").compareTo(
            accounts.findById(source.getId()).orElseThrow().getBalance()));
        assertEquals(0, new BigDecimal("12.00").compareTo(
            accounts.findById(destination.getId()).orElseThrow().getBalance()));
        assertEquals(1, ledger.findByAccountIdOrderByCreatedAtDesc(source.getId()).size());
        assertEquals(1, ledger.findByAccountIdOrderByCreatedAtDesc(destination.getId()).size());
    }
}
