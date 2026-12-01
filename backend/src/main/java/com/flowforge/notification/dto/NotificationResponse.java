package com.flowforge.notification.dto;

import com.flowforge.notification.NotificationDeliveryStatus;
import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import com.flowforge.notification.entity.Notification;

import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
    UUID id,
    UUID organizationId,
    UUID recipientUserId,
    NotificationType notificationType,
    String title,
    String message,
    UUID relatedRequestId,
    UUID relatedTaskId,
    UUID relatedWorkflowId,
    String actionUrl,
    NotificationPriority priority,
    boolean read,
    Instant readAt,
    NotificationDeliveryStatus deliveryStatus,
    String metadataSummary,
    Instant createdAt
) {
    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(
            n.getId(),
            n.getOrganizationId(),
            n.getRecipientUserId(),
            n.getNotificationType(),
            n.getTitle(),
            n.getMessage(),
            n.getRelatedRequestId(),
            n.getRelatedTaskId(),
            n.getRelatedWorkflowId(),
            n.getActionUrl(),
            n.getPriority(),
            n.isRead(),
            n.getReadAt(),
            n.getDeliveryStatus(),
            n.getMetadataSummary(),
            n.getCreatedAt()
        );
    }
}
