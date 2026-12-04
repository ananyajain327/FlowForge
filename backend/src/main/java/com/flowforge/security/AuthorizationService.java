package com.flowforge.security;

import com.flowforge.request.entity.ServiceRequest;
import com.flowforge.task.entity.WorkflowTask;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class AuthorizationService {

    public boolean isAdmin(CustomUserDetails principal) {
        return principal.getRoleNames().contains("ADMIN");
    }

    public boolean isManager(CustomUserDetails principal) {
        return principal.getRoleNames().contains("MANAGER");
    }

    public boolean isPrivileged(CustomUserDetails principal) {
        return isAdmin(principal) || isManager(principal);
    }

    public boolean isRequestOwner(CustomUserDetails principal, ServiceRequest request) {
        return request.getRequester() != null
            && request.getRequester().getId().equals(principal.getId());
    }

    public boolean isTaskAssignedOrEligible(CustomUserDetails principal, WorkflowTask task) {
        if (task.getAssignedUser() != null) {
            return task.getAssignedUser().getId().equals(principal.getId());
        }
        if (task.getAssignedRole() != null) {
            boolean hasRole = principal.getRoleNames().contains(task.getAssignedRole().getName().name());
            boolean deptOk = task.getAssignedDepartment() == null
                || (principal.getDepartmentId() != null && task.getAssignedDepartment().getId().equals(principal.getDepartmentId()));
            return hasRole && deptOk;
        }
        return false;
    }

    public boolean canViewRequest(CustomUserDetails principal, ServiceRequest request, List<WorkflowTask> requestTasks) {
        if (isPrivileged(principal) || isRequestOwner(principal, request)) {
            return true;
        }
        // Approvers may view only when they have a real assignment/eligibility on a task for this request.
        return requestTasks.stream().anyMatch(task -> isTaskAssignedOrEligible(principal, task));
    }

    public boolean canViewRequestRevisions(CustomUserDetails principal, ServiceRequest request, List<WorkflowTask> requestTasks) {
        if (isPrivileged(principal) || isRequestOwner(principal, request)) {
            return true;
        }
        return requestTasks.stream().anyMatch(task -> isTaskAssignedOrEligible(principal, task));
    }

    public boolean canViewTaskApprovalDetails(
        CustomUserDetails principal,
        WorkflowTask task,
        ServiceRequest request,
        boolean isParticipant
    ) {
        if (isPrivileged(principal)) {
            return true;
        }
        if (request != null && isRequestOwner(principal, request)) {
            return true;
        }
        if (isTaskAssignedOrEligible(principal, task)) {
            return true;
        }
        return isParticipant;
    }

    public boolean canSeeSensitiveApprovalData(
        CustomUserDetails principal,
        WorkflowTask task,
        boolean isParticipant
    ) {
        return isPrivileged(principal) || isTaskAssignedOrEligible(principal, task) || isParticipant;
    }
}
