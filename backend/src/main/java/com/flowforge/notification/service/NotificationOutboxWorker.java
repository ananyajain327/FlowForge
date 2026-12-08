package com.flowforge.notification.service;

import com.flowforge.notification.entity.NotificationOutboxEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationOutboxWorker {

    private final NotificationOutboxWorkerStore workerStore;
    private final NotificationOutboxProcessor processor;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public int processPendingEvents() {
        if (!running.compareAndSet(false, true)) {
            log.debug("Notification outbox worker is already running; skipping overlapping poll.");
            return 0;
        }

        try {
            workerStore.recoverStaleEvents();
            String claimToken = UUID.randomUUID().toString();
            List<NotificationOutboxEvent> claimedEvents = workerStore.claimDueEvents(claimToken);
            for (NotificationOutboxEvent outboxEvent : claimedEvents) {
                try {
                    processor.processClaimedEvent(outboxEvent, claimToken);
                } catch (Exception ex) {
                    try {
                        processor.recordFailure(outboxEvent, claimToken, ex);
                    } catch (Exception failureEx) {
                        log.error("Notification outbox event {} failure finalization failed: {}",
                            outboxEvent.getId(), failureEx.getClass().getSimpleName());
                    }
                }
            }
            return claimedEvents.size();
        } finally {
            running.set(false);
        }
    }
}
