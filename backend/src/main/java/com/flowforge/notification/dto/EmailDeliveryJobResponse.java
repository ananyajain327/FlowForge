package com.flowforge.notification.dto;

import com.flowforge.notification.EmailDeliveryStatus;
import com.flowforge.notification.entity.EmailDeliveryJob;

import java.time.Instant;
import java.util.UUID;

public record EmailDeliveryJobResponse(
    UUID id,
    UUID organizationId,
    UUID recipientUserId,
    String recipientEmail,
    String templateName,
    String subject,
    EmailDeliveryStatus status,
    int retryCount,
    int maxRetries,
    Instant nextRetryAt,
    String lastError,
    Instant sentAt,
    Instant createdAt,
    Instant updatedAt
) {
    public static EmailDeliveryJobResponse from(EmailDeliveryJob job) {
        return new EmailDeliveryJobResponse(
            job.getId(),
            job.getOrganizationId(),
            job.getRecipientUserId(),
            job.getRecipientEmail(),
            job.getTemplateName(),
            job.getSubject(),
            job.getStatus(),
            job.getRetryCount(),
            job.getMaxRetries(),
            job.getNextRetryAt(),
            job.getLastError(),
            job.getSentAt(),
            job.getCreatedAt(),
            job.getUpdatedAt()
        );
    }
}
