package com.flowforge.notification.dto;

import com.flowforge.notification.entity.NotificationPreference;

import java.time.Instant;
import java.util.UUID;

public record NotificationPreferenceResponse(
    UUID id,
    UUID organizationId,
    UUID userId,
    boolean inAppEnabled,
    boolean emailEnabled,
    boolean taskAssignmentEnabled,
    boolean approvalEnabled,
    boolean requestStatusEnabled,
    boolean slaWarningEnabled,
    boolean escalationEnabled,
    boolean workflowUpdateEnabled,
    Instant updatedAt
) {
    public static NotificationPreferenceResponse from(NotificationPreference p) {
        return new NotificationPreferenceResponse(
            p.getId(),
            p.getOrganizationId(),
            p.getUserId(),
            p.isInAppEnabled(),
            p.isEmailEnabled(),
            p.isTaskAssignmentEnabled(),
            p.isApprovalEnabled(),
            p.isRequestStatusEnabled(),
            p.isSlaWarningEnabled(),
            p.isEscalationEnabled(),
            p.isWorkflowUpdateEnabled(),
            p.getUpdatedAt()
        );
    }
}
