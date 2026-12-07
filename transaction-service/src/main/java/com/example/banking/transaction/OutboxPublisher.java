package com.example.banking.transaction;

import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final String TOPIC = "banking.transfer.completed.v1";
    private final OutboxEventRepository events;
    private final OutboxService outboxService;
    private final KafkaTemplate<String, String> kafka;

    public OutboxPublisher(OutboxEventRepository events, OutboxService outboxService,
                           KafkaTemplate<String, String> kafka) {
        this.events = events;
        this.outboxService = outboxService;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelayString = "${outbox.poll-interval-ms:1000}")
    public void publishPending() {
        for (OutboxEvent event : events.findTop100ByPublishedAtIsNullOrderByCreatedAtAsc()) {
            try {
                kafka.send(TOPIC, event.getAggregateId().toString(), event.getPayload())
                        .get(5, TimeUnit.SECONDS);
                outboxService.markPublished(event.getId());
            } catch (Exception exception) {
                log.warn("Outbox event {} remains unpublished", event.getId(), exception);
                return;
            }
        }
    }
}
