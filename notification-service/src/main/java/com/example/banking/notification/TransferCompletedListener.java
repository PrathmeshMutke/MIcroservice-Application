package com.example.banking.notification;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class TransferCompletedListener {
    private final NotificationInboxService inbox;

    public TransferCompletedListener(NotificationInboxService inbox) {
        this.inbox = inbox;
    }

    @KafkaListener(topics = "banking.transfer.completed.v1", groupId = "notification-service")
    public void onTransferCompleted(String payload) {
        inbox.receive(payload);
    }
}
