package com.flowforge.notification.service;

import com.flowforge.common.event.FlowForgeNotificationEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Listens for domain notification events and persists in-app notifications /
 * queued email jobs without allowing notification failures to break core
 * workflow, request, approval, or SLA transactions.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationService notificationService;

    @EventListener
    public void onNotificationEvent(FlowForgeNotificationEvent event) {
        try {
            notificationService.processNotificationEvent(event);
        } catch (Exception ex) {
            log.error("Failed to process notification event type={} recipient={}: {}",
                event != null ? event.getType() : null,
                event != null ? event.getRecipientUserId() : null,
                ex.getMessage());
        }
    }
}
