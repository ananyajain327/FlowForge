package com.flowforge.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = "flowforge.notification-outbox.scheduler-enabled",
    havingValue = "true",
    matchIfMissing = true
)
public class NotificationOutboxScheduler {

    private final NotificationOutboxWorker notificationOutboxWorker;

    @Scheduled(fixedDelayString = "${flowforge.notification-outbox.poll-interval-ms:30000}")
    public void pollNotificationOutbox() {
        try {
            int processed = notificationOutboxWorker.processPendingEvents();
            if (processed > 0) {
                log.info("Processed {} notification outbox event(s).", processed);
            }
        } catch (Exception ex) {
            log.error("Notification outbox scheduler encountered an error: {}", ex.getClass().getSimpleName());
        }
    }
}
