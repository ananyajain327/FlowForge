package com.flowforge.task.service;

import com.flowforge.common.exception.BadRequestException;
import com.flowforge.department.Department;
import com.flowforge.request.entity.ServiceRequest;
import com.flowforge.task.TaskPriority;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.AssigneeType;
import com.flowforge.workflow.WorkflowJsonMapper;
import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Resolves configured {@link WorkflowStep} assignee rules and priority safely within an organization.
 */
@Component
@RequiredArgsConstructor
public class TaskAssignmentResolver {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final WorkflowJsonMapper workflowJsonMapper;

    public record ResolvedAssignment(
        User assignedUser,
        Role assignedRole,
        Department assignedDepartment,
        String assignmentType
    ) {}

    public ResolvedAssignment resolve(WorkflowInstance instance, WorkflowStep step, ServiceRequest request) {
        UUID orgId = instance.getOrganizationId();
        AssigneeType type = step.getAssigneeType() == null ? AssigneeType.ROLE : step.getAssigneeType();
        Department reqDept = request != null ? request.getDepartment() : instance.getInitiatedBy().getDepartment();

        return switch (type) {
            case USER -> resolveSpecificUser(orgId, step);
            case ROLE -> resolveRole(step, null);
            case DEPARTMENT_MANAGER -> resolveDepartmentManager(orgId, reqDept, step);
            case REQUESTER -> new ResolvedAssignment(instance.getInitiatedBy(), null, reqDept, "REQUESTER");
        };
    }

    public TaskPriority resolvePriority(WorkflowStep step) {
        Map<String, Object> config = workflowJsonMapper.readMap(step.getConfigJson());
        Object raw = config.get("priority");
        if (raw == null) {
            return TaskPriority.NORMAL;
        }
        try {
            return TaskPriority.valueOf(raw.toString().trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return TaskPriority.NORMAL;
        }
    }

    private ResolvedAssignment resolveSpecificUser(UUID orgId, WorkflowStep step) {
        if (step.getAssigneeUser() == null) {
            throw new BadRequestException("Step '" + step.getStepKey() + "' requires an assignee user");
        }
        User user = userRepository.findByIdAndOrganizationId(step.getAssigneeUser().getId(), orgId)
            .orElseThrow(() -> new BadRequestException("Configured assignee user does not belong to this organization"));
        if (!user.isActive()) {
            throw new BadRequestException("Cannot assign task to inactive user: " + user.getEmail());
        }
        return new ResolvedAssignment(user, null, user.getDepartment(), "USER");
    }

    private ResolvedAssignment resolveRole(WorkflowStep step, Department departmentScope) {
        Role role = step.getAssigneeRole();
        if (role == null) {
            role = roleRepository.findByName(RoleName.APPROVER)
                .orElseThrow(() -> new BadRequestException("Default APPROVER role not found"));
        }
        return new ResolvedAssignment(null, role, departmentScope, "ROLE");
    }

    private ResolvedAssignment resolveDepartmentManager(UUID orgId, Department dept, WorkflowStep step) {
        if (dept != null && dept.getManager() != null) {
            User manager = userRepository.findByIdAndOrganizationId(dept.getManager().getId(), orgId).orElse(null);
            if (manager != null && manager.isActive()) {
                return new ResolvedAssignment(manager, null, dept, "DEPARTMENT_MANAGER");
            }
        }
        Role managerRole = roleRepository.findByName(RoleName.MANAGER)
            .orElseGet(() -> step.getAssigneeRole() != null
                ? step.getAssigneeRole()
                : roleRepository.findByName(RoleName.APPROVER).orElseThrow());
        return new ResolvedAssignment(null, managerRole, dept, "DEPARTMENT_MANAGER_ROLE");
    }
}
