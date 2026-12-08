package com.flowforge.notification.service;

import com.flowforge.notification.NotificationOutboxRetryPolicy;
import com.flowforge.notification.NotificationOutboxStatus;
import com.flowforge.notification.dto.NotificationOutboxPayload;
import com.flowforge.notification.entity.NotificationOutboxEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationOutboxProcessor {

    private final NotificationOutboxStore outboxStore;
    private final NotificationOutboxWorkerStore workerStore;
    private final NotificationService notificationService;
    private final NotificationOutboxRetryPolicy retryPolicy;
    private final Clock clock;

    @Transactional
    public void processClaimedEvent(NotificationOutboxEvent outboxEvent, String claimToken) {
        if (outboxEvent == null) {
            return;
        }
        NotificationOutboxPayload payload = outboxStore.readPayload(outboxEvent.getPayloadJson());
        if (payload.payloadVersion() != NotificationOutboxPayload.VERSION_1) {
            throw new IllegalArgumentException(
                "Unsupported notification outbox payload version: " + payload.payloadVersion()
            );
        }
        validateEventType(outboxEvent, payload);
        if (payload.organizationId() == null || !payload.organizationId().equals(outboxEvent.getOrganizationId())) {
            throw new IllegalArgumentException("Notification outbox payload organization does not match row");
        }

        notificationService.processNotificationEvent(outboxStore.toEvent(payload));

        Instant now = Instant.now(clock);
        if (!workerStore.markProcessed(outboxEvent.getId(), claimToken, now)) {
            throw new IllegalStateException("Notification outbox claim token no longer matches");
        }
    }

    @Transactional
    public void recordFailure(NotificationOutboxEvent outboxEvent, String claimToken, Throwable error) {
        if (outboxEvent == null) {
            return;
        }
        int nextRetryCount = outboxEvent.getRetryCount() + 1;
        int maxRetries = Math.max(1, outboxEvent.getMaxRetries());
        boolean permanent = retryPolicy.isPermanent(nextRetryCount, maxRetries);
        NotificationOutboxStatus status = permanent
            ? NotificationOutboxStatus.FAILED
            : NotificationOutboxStatus.RETRYING;
        String lastError = sanitize(error);
        Instant now = Instant.now(clock);
        Instant nextRetryAt = permanent ? null : retryPolicy.nextRetryAt(nextRetryCount, now);

        if (permanent) {
            log.error("Notification outbox event {} permanently failed after {} attempt(s): {}",
                outboxEvent.getId(), nextRetryCount, lastError);
        } else {
            log.warn("Notification outbox event {} failed (attempt {}/{}); retrying at {}",
                outboxEvent.getId(), nextRetryCount, maxRetries, nextRetryAt);
        }

        boolean updated = workerStore.markFailure(
            outboxEvent.getId(),
            claimToken,
            nextRetryCount,
            status,
            lastError,
            nextRetryAt
        );
        if (!updated) {
            log.warn("Notification outbox event {} failure could not be recorded because its "
                + "PROCESSING claim no longer matched.", outboxEvent.getId());
        }
    }

    private void validateEventType(NotificationOutboxEvent outboxEvent, NotificationOutboxPayload payload) {
        String rowEventType = outboxEvent.getEventType();
        String payloadEventType = payload.eventType();
        if (!NotificationOutboxPayload.EVENT_TYPE_NOTIFICATION_REQUESTED.equals(payloadEventType)) {
            throw new IllegalArgumentException("Unsupported notification outbox event type");
        }
        if (rowEventType == null || !rowEventType.equals(payloadEventType)) {
            throw new IllegalArgumentException("Notification outbox payload event type does not match row");
        }
    }

    private String sanitize(Throwable error) {
        if (error == null) {
            return "Unknown notification outbox processing failure";
        }
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = error.getClass().getSimpleName();
        if (!root.getClass().equals(error.getClass())) {
            message += " caused by " + root.getClass().getSimpleName();
        }
        return message.length() <= 1000 ? message : message.substring(0, 1000);
    }
}
