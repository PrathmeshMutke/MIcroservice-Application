package com.example.banking.transaction;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BankTransferTest {
    @Test
    void transferStartsPendingAndCanBeCompleted() {
        BankTransfer transfer = new BankTransfer(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("10.00"), "usd", "user-subject");

        assertEquals(TransferStatus.PENDING, transfer.getStatus());
        assertEquals("USD", transfer.getCurrency());

        transfer.complete();

        assertEquals(TransferStatus.COMPLETED, transfer.getStatus());
    }
}
