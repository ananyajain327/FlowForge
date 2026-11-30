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
import com.flowforge.workflow.ApprovalPolicy;
import com.flowforge.workflow.AssigneeType;
import com.flowforge.workflow.WorkflowJsonMapper;
import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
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

    /**
     * Resolves an ordered list of concrete approvers for multi-approver policies
     * (ALL_APPROVERS, SEQUENTIAL, PARALLEL). Returns empty list for ANY_ONE so
     * standard single/logical-role assignment is used.
     */
    public List<User> resolveApproverSequence(WorkflowInstance instance, WorkflowStep step, ServiceRequest request) {
        ApprovalPolicy policy = step.getApprovalPolicy() == null ? ApprovalPolicy.ANY_ONE : step.getApprovalPolicy();
        UUID orgId = instance.getOrganizationId();
        Map<String, Object> config = workflowJsonMapper.readMap(step.getConfigJson());

        Object configuredIds = config.get("approverUserIds");
        if (configuredIds instanceof List<?> rawList && !rawList.isEmpty()) {
            List<User> result = new ArrayList<>();
            for (Object item : rawList) {
                if (item == null) continue;
                UUID uid = UUID.fromString(item.toString().trim());
                User u = userRepository.findByIdAndOrganizationId(uid, orgId)
                    .orElseThrow(() -> new BadRequestException("Configured approver does not belong to this organization"));
                if (!u.isActive()) {
                    throw new BadRequestException("Configured approver is inactive: " + u.getEmail());
                }
                result.add(u);
            }
            if (!result.isEmpty()) {
                return result;
            }
        }

        if (policy == ApprovalPolicy.ANY_ONE) {
            return List.of();
        }

        AssigneeType type = step.getAssigneeType() == null ? AssigneeType.ROLE : step.getAssigneeType();
        if (type == AssigneeType.ROLE) {
            Role role = step.getAssigneeRole();
            RoleName roleName = role != null ? role.getName() : RoleName.APPROVER;
            return userRepository.findActiveUsersByOrganizationIdAndRoleName(orgId, roleName);
        }

        ResolvedAssignment single = resolve(instance, step, request);
        return single.assignedUser() != null ? List.of(single.assignedUser()) : List.of();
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
