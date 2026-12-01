package com.flowforge.notification.dto;

public record UpdateNotificationPreferenceRequest(
    Boolean inAppEnabled,
    Boolean emailEnabled,
    Boolean taskAssignmentEnabled,
    Boolean approvalEnabled,
    Boolean requestStatusEnabled,
    Boolean slaWarningEnabled,
    Boolean escalationEnabled,
    Boolean workflowUpdateEnabled
) {
}
