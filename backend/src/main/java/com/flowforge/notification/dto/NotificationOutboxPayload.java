package com.flowforge.notification.dto;

import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;

import java.util.UUID;

public record NotificationOutboxPayload(
    int payloadVersion,
    String eventType,
    UUID organizationId,
    UUID recipientUserId,
    String recipientEmail,
    String recipientName,
    NotificationType type,
    NotificationPriority priority,
    String title,
    String message,
    UUID relatedRequestId,
    UUID relatedTaskId,
    UUID relatedWorkflowId,
    String actionUrl,
    String dedupKey,
    String metadataSummary,
    String emailTemplate,
    String emailSubject,
    boolean critical,
    boolean sendEmail
) {
    public static final int VERSION_1 = 1;
    public static final String EVENT_TYPE_NOTIFICATION_REQUESTED = "NOTIFICATION_REQUESTED";
}
