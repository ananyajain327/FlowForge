package com.flowforge.notification.service;

import com.flowforge.common.util.NullSafe;
import com.flowforge.notification.NotificationType;
import com.flowforge.notification.dto.NotificationPreferenceResponse;
import com.flowforge.notification.dto.UpdateNotificationPreferenceRequest;
import com.flowforge.notification.entity.NotificationPreference;
import com.flowforge.notification.repository.NotificationPreferenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationPreferenceService {

    private final NotificationPreferenceRepository preferenceRepository;

    @Transactional
    public NotificationPreference getOrCreateEntity(UUID organizationId, UUID userId) {
        UUID orgId = NullSafe.uuid(organizationId);
        UUID uid = NullSafe.uuid(userId);
        return preferenceRepository.findByOrganizationIdAndUserId(orgId, uid)
            .orElseGet(() -> {
                NotificationPreference pref = new NotificationPreference();
                pref.setOrganizationId(orgId);
                pref.setUserId(uid);
                return preferenceRepository.save(pref);
            });
    }

    @Transactional
    public NotificationPreferenceResponse getPreferences(UUID organizationId, UUID userId) {
        return NotificationPreferenceResponse.from(getOrCreateEntity(organizationId, userId));
    }

    @Transactional
    public NotificationPreferenceResponse updatePreferences(
        UUID organizationId,
        UUID userId,
        UpdateNotificationPreferenceRequest request
    ) {
        NotificationPreference pref = getOrCreateEntity(organizationId, userId);
        if (request.inAppEnabled() != null) {
            pref.setInAppEnabled(request.inAppEnabled());
        }
        if (request.emailEnabled() != null) {
            pref.setEmailEnabled(request.emailEnabled());
        }
        if (request.taskAssignmentEnabled() != null) {
            pref.setTaskAssignmentEnabled(request.taskAssignmentEnabled());
        }
        if (request.approvalEnabled() != null) {
            pref.setApprovalEnabled(request.approvalEnabled());
        }
        if (request.requestStatusEnabled() != null) {
            pref.setRequestStatusEnabled(request.requestStatusEnabled());
        }
        if (request.slaWarningEnabled() != null) {
            pref.setSlaWarningEnabled(request.slaWarningEnabled());
        }
        if (request.escalationEnabled() != null) {
            pref.setEscalationEnabled(request.escalationEnabled());
        }
        if (request.workflowUpdateEnabled() != null) {
            pref.setWorkflowUpdateEnabled(request.workflowUpdateEnabled());
        }
        return NotificationPreferenceResponse.from(preferenceRepository.save(pref));
    }

    public boolean isCategoryEnabled(NotificationPreference pref, NotificationType type, boolean critical) {
        if (critical || type == NotificationType.SYSTEM_ALERT) {
            return true;
        }
        if (pref == null || type == null) {
            return true;
        }
        return switch (type) {
            case TASK_ASSIGNED, TASK_REASSIGNED, TASK_DELEGATED -> pref.isTaskAssignmentEnabled();
            case APPROVAL_PENDING, TASK_APPROVED, TASK_REJECTED, TASK_SENT_BACK, INFORMATION_REQUESTED ->
                pref.isApprovalEnabled();
            case REQUEST_SUBMITTED, REQUEST_APPROVED, REQUEST_REJECTED, REQUEST_SENT_BACK,
                 REQUEST_INFORMATION_REQUIRED, REQUEST_RESUBMITTED, REQUEST_COMPLETED, REQUEST_CANCELLED ->
                pref.isRequestStatusEnabled();
            case SLA_WARNING, SLA_BREACH, SLA_RESOLVED -> pref.isSlaWarningEnabled();
            case ESCALATION -> pref.isEscalationEnabled();
            case WORKFLOW_PUBLISHED, WORKFLOW_UPDATED, WORKFLOW_ARCHIVED, WORKFLOW_EXECUTION_FAILED ->
                pref.isWorkflowUpdateEnabled();
            case USER_INVITED, USER_INVITATION_ACCEPTED, USER_ROLE_CHANGED, DEPARTMENT_ADDED,
                 DEPARTMENT_REMOVED, SYSTEM_ALERT -> true;
        };
    }
}
