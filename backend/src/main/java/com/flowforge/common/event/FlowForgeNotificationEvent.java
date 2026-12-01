package com.flowforge.common.event;

import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import lombok.Builder;
import lombok.Getter;

import java.util.UUID;

/**
 * Loosely coupled application event published by domain modules to trigger
 * in-app notifications and optional email delivery without coupling callers
 * to notification or SMTP internals.
 */
@Getter
@Builder
public class FlowForgeNotificationEvent {

    private final UUID organizationId;
    private final UUID recipientUserId;
    private final String recipientEmail;
    private final String recipientName;
    private final NotificationType type;
    private final NotificationPriority priority;
    private final String title;
    private final String message;
    private final UUID relatedRequestId;
    private final UUID relatedTaskId;
    private final UUID relatedWorkflowId;
    private final String actionUrl;
    private final String dedupKey;
    private final String metadataSummary;
    private final String emailTemplate;
    private final String emailSubject;
    private final boolean critical;
    private final boolean sendEmail;
}
