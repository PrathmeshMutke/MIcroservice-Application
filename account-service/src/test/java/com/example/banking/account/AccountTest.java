package com.example.banking.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountTest {
    @Test
    void debitsAndCreditsUpdateTheBalance() {
        Account account = new Account(UUID.randomUUID(), "USD", "test-user");
        account.credit(new BigDecimal("100.00"));

        account.debit(new BigDecimal("35.25"));

        assertEquals(new BigDecimal("64.75"), account.getBalance());
    }

    @Test
    void debitCannotOverdrawTheAccount() {
        Account account = new Account(UUID.randomUUID(), "USD", "test-user");
        account.credit(new BigDecimal("10.00"));

        assertThrows(InsufficientFundsException.class,
                () -> account.debit(new BigDecimal("10.01")));
        assertEquals(new BigDecimal("10.00"), account.getBalance());
    }
}
