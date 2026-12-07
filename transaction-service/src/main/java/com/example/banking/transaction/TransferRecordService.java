package com.example.banking.transaction;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TransferRecordService {
    private final TransferRepository transfers;
    private final OutboxEventRepository outbox;
    private final ObjectMapper objectMapper;

    public TransferRecordService(TransferRepository transfers, OutboxEventRepository outbox, ObjectMapper objectMapper) {
        this.transfers = transfers;
        this.outbox = outbox;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public BankTransfer createPending(BankTransfer transfer) {
        return transfers.saveAndFlush(transfer);
    }

    @Transactional
    public BankTransfer complete(UUID id) {
        BankTransfer transfer = find(id);
        if (transfer.getStatus() == TransferStatus.COMPLETED) {
            return transfer;
        }
        transfer.complete();
        UUID eventId = UUID.randomUUID();
        try {
            outbox.save(new OutboxEvent(eventId, transfer.getId(), "TransferCompleted",
                    objectMapper.writeValueAsString(TransferCompletedEvent.from(eventId, transfer))));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize transfer event", exception);
        }
        return transfer;
    }

    @Transactional
    public BankTransfer fail(UUID id, String reason) {
        BankTransfer transfer = find(id);
        transfer.fail(reason);
        return transfer;
    }

    @Transactional(readOnly = true)
    public BankTransfer get(UUID id) {
        return find(id);
    }

    private BankTransfer find(UUID id) {
        return transfers.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transfer not found"));
    }

    public record TransferCompletedEvent(UUID eventId, UUID transferId, UUID sourceAccountId,
                                         UUID destinationAccountId, java.math.BigDecimal amount,
                                         String currency, java.time.Instant completedAt) {
        static TransferCompletedEvent from(UUID eventId, BankTransfer transfer) {
            return new TransferCompletedEvent(eventId, transfer.getId(), transfer.getSourceAccountId(),
                    transfer.getDestinationAccountId(), transfer.getAmount(), transfer.getCurrency(),
                    java.time.Instant.now());
        }
    }
}
