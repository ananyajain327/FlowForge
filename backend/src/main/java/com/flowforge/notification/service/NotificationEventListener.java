package com.flowforge.notification.service;

import com.flowforge.common.event.FlowForgeNotificationEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Persists notification events into the durable notification outbox in the same
 * business transaction. Worker delivery is implemented in the next phase.
 */
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationOutboxStore notificationOutboxStore;

    @EventListener
    public void onNotificationEvent(FlowForgeNotificationEvent event) {
        notificationOutboxStore.enqueue(event);
    }
}
