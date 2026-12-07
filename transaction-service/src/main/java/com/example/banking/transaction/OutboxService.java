package com.example.banking.transaction;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxService {
    private final OutboxEventRepository events;

    public OutboxService(OutboxEventRepository events) {
        this.events = events;
    }

    @Transactional
    public void markPublished(UUID eventId) {
        events.findById(eventId).ifPresent(event -> event.markPublished(Instant.now()));
    }
}
