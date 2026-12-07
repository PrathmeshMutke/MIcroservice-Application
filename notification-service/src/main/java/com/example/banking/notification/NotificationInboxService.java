package com.example.banking.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationInboxService {
    private static final Logger log = LoggerFactory.getLogger(NotificationInboxService.class);
    private final ProcessedEventRepository processedEvents;
    private final ObjectMapper objectMapper;

    public NotificationInboxService(ProcessedEventRepository processedEvents, ObjectMapper objectMapper) {
        this.processedEvents = processedEvents;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void receive(String payload) {
        try {
            JsonNode event = objectMapper.readTree(payload);
            UUID eventId = UUID.fromString(event.required("eventId").asText());
            if (processedEvents.existsById(eventId)) {
                log.debug("Ignoring duplicate event {}", eventId);
                return;
            }
            processedEvents.save(new ProcessedEvent(eventId));
            log.info("Recorded transfer-completed notification event {}", eventId);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid transfer event payload", exception);
        }
    }
}
