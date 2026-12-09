package com.flowforge.task.service;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.response.PageResponse;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import com.flowforge.request.dto.ActivityResponseDto;
import com.flowforge.request.dto.CommentRequestDto;
import com.flowforge.request.dto.CommentResponseDto;
import com.flowforge.request.entity.ServiceRequest;
import com.flowforge.request.service.SequenceGeneratorService;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.sla.service.SlaLifecycleService;
import com.flowforge.task.TaskPriority;
import com.flowforge.task.TaskStatus;
import com.flowforge.task.TaskType;
import com.flowforge.task.dto.AssignTaskRequest;
import com.flowforge.task.dto.TaskAssignmentDto;
import com.flowforge.task.dto.TaskDetailResponse;
import com.flowforge.task.dto.TaskDelegationCandidateResponse;
import com.flowforge.task.dto.TaskStatsResponse;
import com.flowforge.task.dto.TaskSummaryResponse;
import com.flowforge.task.dto.UpdateTaskStatusRequest;
import com.flowforge.task.entity.TaskActivity;
import com.flowforge.task.entity.TaskAssignment;
import com.flowforge.task.entity.TaskComment;
import com.flowforge.task.entity.WorkflowTask;
import com.flowforge.task.repository.TaskActivityRepository;
import com.flowforge.task.repository.TaskAssignmentRepository;
import com.flowforge.task.repository.TaskCommentRepository;
import com.flowforge.task.repository.WorkflowTaskRepository;
import com.flowforge.task.service.TaskAssignmentResolver.ResolvedAssignment;
import com.flowforge.user.RoleName;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import com.flowforge.workflowengine.entity.WorkflowInstanceData;
import com.flowforge.workflowengine.repository.WorkflowInstanceDataRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TaskService {

    private static final List<TaskStatus> OPEN_STATUSES = List.of(TaskStatus.PENDING, TaskStatus.IN_PROGRESS);
    private static final Map<String, String> ALLOWED_SORT_FIELDS = Map.of(
        "createdAt", "createdAt",
        "dueAt", "dueAt",
        "priority", "priority",
        "status", "status",
        "taskNumber", "taskNumber"
    );

    private final WorkflowTaskRepository taskRepository;
    private final TaskAssignmentRepository assignmentRepository;
    private final TaskCommentRepository commentRepository;
    private final TaskActivityRepository activityRepository;
    private final WorkflowInstanceDataRepository instanceDataRepository;
    private final UserRepository userRepository;
    private final SequenceGeneratorService sequenceGenerator;
    private final TaskAssignmentResolver assignmentResolver;
    private final SlaLifecycleService slaLifecycleService;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Generates a task when a workflow instance reaches an APPROVAL step.
     * Prevents duplicate open tasks for the same instance + step.
     */
    @Transactional
    public void createTaskForApprovalStep(WorkflowInstance instance, WorkflowStep step, ServiceRequest request) {
        boolean alreadyExists = taskRepository.existsByWorkflowInstanceIdAndWorkflowStepIdAndStatusIn(
            instance.getId(), step.getId(), OPEN_STATUSES
        );
        if (alreadyExists) {
            return;
        }

        UUID orgId = instance.getOrganizationId();
        ResolvedAssignment resolved = assignmentResolver.resolve(instance, step, request);
        TaskPriority priority = assignmentResolver.resolvePriority(step);

        WorkflowTask task = new WorkflowTask();
        task.setTaskNumber(sequenceGenerator.nextTaskNumber(orgId));
        task.setOrganizationId(orgId);
        task.setRequest(request);
        task.setWorkflowInstance(instance);
        task.setWorkflowStep(step);
        task.setAssignedUser(resolved.assignedUser());
        task.setAssignedRole(resolved.assignedRole());
        task.setAssignedDepartment(resolved.assignedDepartment());
        task.setTitle(request != null
            ? step.getName() + " - " + request.getTitle()
            : step.getName());
        task.setDescription(step.getDescription());
        task.setTaskType(TaskType.APPROVAL);
        task.setPriority(priority);
        task.setStatus(TaskStatus.PENDING);

        Instant now = Instant.now();
        if (step.getApprovalDeadlineHours() != null && step.getApprovalDeadlineHours() > 0) {
            task.setDueAt(now.plus(step.getApprovalDeadlineHours(), ChronoUnit.HOURS));
        }
        if (resolved.assignedUser() != null) {
            task.setAssignedAt(now);
        }

        task = taskRepository.save(task);

        TaskAssignment assignment = new TaskAssignment();
        assignment.setTask(task);
        assignment.setOrganizationId(orgId);
        assignment.setAssigneeUser(resolved.assignedUser());
        assignment.setAssigneeRole(resolved.assignedRole());
        assignment.setAssignedBy(instance.getInitiatedBy());
        String initialAction = "INITIAL_" + resolved.assignmentType();
        assignment.setAction(initialAction.length() > 30 ? initialAction.substring(0, 30) : initialAction);
        assignment.setNotes("Generated at step: " + step.getName());
        assignment.setAssignedAt(now);
        assignmentRepository.save(assignment);

        recordActivity(task, instance.getInitiatedBy(), "TASK_CREATED",
            "Task " + task.getTaskNumber() + " created for step '" + step.getName() + "'");
        slaLifecycleService.startSlaForTask(task);
        if (resolved.assignedUser() != null) {
            publishTaskAssignedEvent(task, resolved.assignedUser(), NotificationType.TASK_ASSIGNED, "task-assigned:" + task.getId());
        }
    }

    @Transactional
    public WorkflowTask createTaskForSpecificApprover(
        WorkflowInstance instance,
        WorkflowStep step,
        ServiceRequest request,
        User approver,
        int sequenceIndex
    ) {
        UUID orgId = instance.getOrganizationId();
        TaskPriority priority = assignmentResolver.resolvePriority(step);
        Instant now = Instant.now();

        WorkflowTask task = new WorkflowTask();
        task.setTaskNumber(sequenceGenerator.nextTaskNumber(orgId));
        task.setOrganizationId(orgId);
        task.setRequest(request);
        task.setWorkflowInstance(instance);
        task.setWorkflowStep(step);
        task.setAssignedUser(approver);
        task.setAssignedRole(step.getAssigneeRole());
        task.setAssignedDepartment(request != null ? request.getDepartment() : approver.getDepartment());
        task.setTitle(request != null ? step.getName() + " - " + request.getTitle() : step.getName());
        task.setDescription(step.getDescription());
        task.setTaskType(TaskType.APPROVAL);
        task.setPriority(priority);
        task.setStatus(TaskStatus.PENDING);
        task.setAssignedAt(now);
        if (step.getApprovalDeadlineHours() != null && step.getApprovalDeadlineHours() > 0) {
            task.setDueAt(now.plus(step.getApprovalDeadlineHours(), ChronoUnit.HOURS));
        }
        task = taskRepository.save(task);

        recordAssignment(task, approver, step.getAssigneeRole(), instance.getInitiatedBy(),
            "INITIAL_POLICY_STEP_" + sequenceIndex, "Generated at step: " + step.getName(), now);
        recordActivity(task, instance.getInitiatedBy(), "TASK_CREATED",
            "Task " + task.getTaskNumber() + " assigned to " + approver.getFullName());
        slaLifecycleService.startSlaForTask(task);
        publishTaskAssignedEvent(task, approver, NotificationType.TASK_ASSIGNED, "task-assigned:" + task.getId());
        return task;
    }

    @Transactional
    public WorkflowTask createActionRequiredTaskForRequester(
        WorkflowInstance instance,
        WorkflowStep step,
        ServiceRequest request,
        User requester,
        String title,
        String description
    ) {
        UUID orgId = instance.getOrganizationId();
        Instant now = Instant.now();

        WorkflowTask task = new WorkflowTask();
        task.setTaskNumber(sequenceGenerator.nextTaskNumber(orgId));
        task.setOrganizationId(orgId);
        task.setRequest(request);
        task.setWorkflowInstance(instance);
        task.setWorkflowStep(step);
        task.setAssignedUser(requester);
        task.setAssignedDepartment(request != null ? request.getDepartment() : requester.getDepartment());
        task.setTitle(title);
        task.setDescription(description);
        task.setTaskType(TaskType.ACTION_REQUIRED);
        task.setPriority(TaskPriority.HIGH);
        task.setStatus(TaskStatus.PENDING);
        task.setAssignedAt(now);
        task = taskRepository.save(task);

        recordAssignment(task, requester, null, requester, "INFORMATION_REQUESTED", description, now);
        recordActivity(task, requester, "TASK_CREATED",
            "Action-required task " + task.getTaskNumber() + " created for requester");
        return task;
    }

    @Transactional
    public void completeOpenActionRequiredTasks(UUID instanceId, User actor) {
        List<WorkflowTask> openTasks = taskRepository.findByWorkflowInstanceIdAndStatusIn(instanceId, OPEN_STATUSES);
        Instant now = Instant.now();
        for (WorkflowTask task : openTasks) {
            if (task.getTaskType() == TaskType.ACTION_REQUIRED) {
                task.setStatus(TaskStatus.COMPLETED);
                task.setCompletedAt(now);
                taskRepository.save(task);
                recordActivity(task, actor, "TASK_COMPLETED", "Requester submitted requested information");
            }
        }
    }

    @Transactional
    public void cancelOpenTasksForInstance(UUID instanceId, User actor, String reason) {
        List<WorkflowTask> openTasks = taskRepository.findByWorkflowInstanceIdAndStatusIn(instanceId, OPEN_STATUSES);
        Instant now = Instant.now();
        for (WorkflowTask task : openTasks) {
            task.setStatus(TaskStatus.CANCELLED);
            task.setCompletedAt(now);
            taskRepository.save(task);
            recordActivity(task, actor, "TASK_CANCELLED",
                reason != null ? reason : "Workflow instance was cancelled");
            slaLifecycleService.cancelSlaForTask(task, reason);
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskSummaryResponse> getMyInbox(
        CustomUserDetails principal,
        String mode,
        TaskStatus status,
        TaskPriority priority,
        UUID workflowId,
        UUID departmentId,
        boolean overdueOnly,
        Instant fromDate,
        Instant toDate,
        String search,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        UUID userId = NullSafe.uuid(principal.getId());
        Set<RoleName> userRoles = parseRoles(principal);
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "createdAt", Sort.Direction.DESC
        );
        String normalizedMode = normalizeInboxMode(mode);

        Page<WorkflowTask> result = taskRepository.searchTasks(
            orgId,
            true,
            userId,
            userRoles,
            principal.getDepartmentId(),
            normalizedMode,
            status,
            priority,
            workflowId,
            departmentId,
            overdueOnly,
            Instant.now(),
            fromDate,
            toDate,
            PaginationUtils.normalizeSearch(search),
            pageable
        );
        return PageResponse.from(result.map(this::toSummary));
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskSummaryResponse> listTasks(
        CustomUserDetails principal,
        TaskStatus status,
        TaskPriority priority,
        UUID workflowId,
        UUID departmentId,
        boolean overdueOnly,
        Instant fromDate,
        Instant toDate,
        String search,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        UUID userId = NullSafe.uuid(principal.getId());
        boolean isPrivileged = isAdminOrManager(principal);
        Set<RoleName> userRoles = parseRoles(principal);
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "createdAt", Sort.Direction.DESC
        );

        Page<WorkflowTask> result = taskRepository.searchTasks(
            orgId,
            !isPrivileged,
            userId,
            userRoles,
            principal.getDepartmentId(),
            null,
            status,
            priority,
            workflowId,
            departmentId,
            overdueOnly,
            Instant.now(),
            fromDate,
            toDate,
            PaginationUtils.normalizeSearch(search),
            pageable
        );
        return PageResponse.from(result.map(this::toSummary));
    }

    @Transactional(readOnly = true)
    public List<TaskDelegationCandidateResponse> listDelegationCandidates(CustomUserDetails principal, UUID taskId) {
        WorkflowTask task = loadAuthorizedTask(principal, taskId);
        if (task.getTaskType() != TaskType.APPROVAL) {
            throw new BadRequestException("Delegation candidates are only available for approval tasks");
        }
        if (!OPEN_STATUSES.contains(task.getStatus())) {
            throw new BadRequestException("Only open approval tasks can be delegated");
        }
        if (!task.getWorkflowStep().isAllowReassignment()) {
            throw new BadRequestException("Delegation is not permitted for this workflow step");
        }

        boolean isAssignee = task.getAssignedUser() != null && task.getAssignedUser().getId().equals(principal.getId());
        boolean isEligible = isEligibleForUnassignedTask(principal, task);
        if (!isAssignee && !isAdminOrManager(principal) && !isEligible) {
            throw new AccessDeniedException("You do not have permission to view delegation candidates for this task");
        }

        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        RoleName requiredRole = task.getAssignedRole() != null
            ? task.getAssignedRole().getName()
            : (task.getWorkflowStep().getAssigneeRole() != null
                ? task.getWorkflowStep().getAssigneeRole().getName()
                : RoleName.ADMIN);
        UUID deptId = task.getAssignedDepartment() != null ? task.getAssignedDepartment().getId() : null;
        return userRepository.findActiveDelegationCandidates(orgId, requiredRole, deptId, principal.getId()).stream()
            .map(u -> new TaskDelegationCandidateResponse(u.getId(), u.getFullName(), u.getEmail()))
            .toList();
    }

    @Transactional(readOnly = true)
    public TaskDetailResponse getTask(CustomUserDetails principal, UUID taskId) {
        WorkflowTask task = loadAuthorizedTask(principal, taskId);
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());

        Map<String, Object> formData = loadInstanceFormData(task.getWorkflowInstance().getId());
        List<TaskAssignmentDto> assignments = assignmentRepository
            .findByTaskIdAndOrgOrderByAssignedAtAsc(task.getId(), orgId)
            .stream()
            .map(this::toAssignmentDto)
            .toList();
        List<ActivityResponseDto> activity = activityRepository
            .findByTaskIdAndOrgOrderByOccurredAtAsc(task.getId(), orgId)
            .stream()
            .map(a -> new ActivityResponseDto(
                a.getId(),
                a.getActor() != null ? a.getActor().getId() : null,
                a.getActor() != null ? a.getActor().getFullName() : "System",
                a.getAction(),
                a.getDetails(),
                a.getOccurredAt()
            ))
            .toList();
        List<CommentResponseDto> comments = commentRepository
            .findByTaskIdAndOrgOrderByCreatedAtAsc(task.getId(), orgId)
            .stream()
            .map(c -> new CommentResponseDto(
                c.getId(), c.getAuthor().getId(), c.getAuthor().getFullName(),
                c.getBody(), c.getCreatedAt(), c.getUpdatedAt()
            ))
            .toList();

        return toDetail(task, formData, assignments, activity, comments);
    }

    @Transactional
    public TaskDetailResponse assignTask(CustomUserDetails principal, UUID taskId, AssignTaskRequest request) {
        WorkflowTask task = loadAuthorizedTask(principal, taskId);
        if (!OPEN_STATUSES.contains(task.getStatus())) {
            throw new BadRequestException("Only PENDING or IN_PROGRESS tasks can be assigned or claimed");
        }

        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        User actor = userRepository.findById(NullSafe.uuid(principal.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        String action = request.action();
        Instant now = Instant.now();

        switch (action) {
            case "CLAIM" -> {
                if (task.getAssignedUser() != null && !task.getAssignedUser().getId().equals(actor.getId())) {
                    throw new BadRequestException("Task is already claimed by another user");
                }
                if (!isAdminOrManager(principal) && !isEligibleForUnassignedTask(principal, task)) {
                    throw new AccessDeniedException("You are not eligible to claim this task");
                }
                task.setAssignedUser(actor);
                task.setAssignedAt(now);
                taskRepository.save(task);
                TaskAssignment assignment = recordAssignment(task, actor, task.getAssignedRole(), actor, "CLAIMED", request.notes(), now);
                recordActivity(task, actor, "TASK_CLAIMED", "Claimed by " + actor.getFullName());
                publishTaskAssignedEvent(task, actor, NotificationType.TASK_ASSIGNED, "task-claimed:" + assignment.getId());
            }
            case "ASSIGN", "REASSIGN" -> {
                boolean canReassign = isAdminOrManager(principal)
                    || (task.getAssignedUser() != null && task.getAssignedUser().getId().equals(actor.getId())
                        && task.getWorkflowStep().isAllowReassignment());
                if (!canReassign) {
                    throw new AccessDeniedException("You do not have permission to assign this task");
                }
                if (request.assigneeUserId() == null) {
                    throw new BadRequestException("assigneeUserId is required for ASSIGN action");
                }
                User target = userRepository.findByIdAndOrganizationId(request.assigneeUserId(), orgId)
                    .orElseThrow(() -> new ResourceNotFoundException("Target user not found in your organization"));
                if (!target.isActive()) {
                    throw new BadRequestException("Cannot assign task to an inactive user");
                }
                task.setAssignedUser(target);
                task.setAssignedAt(now);
                taskRepository.save(task);
                TaskAssignment assignment = recordAssignment(task, target, task.getAssignedRole(), actor, action, request.notes(), now);
                recordActivity(task, actor, "TASK_ASSIGNED", "Assigned to " + target.getFullName());
                String dedupKey = "REASSIGN".equals(action)
                    ? "task-reassigned:" + assignment.getId()
                    : "task-assigned:" + assignment.getId();
                publishTaskAssignedEvent(
                    task,
                    target,
                    "REASSIGN".equals(action) ? NotificationType.TASK_REASSIGNED : NotificationType.TASK_ASSIGNED,
                    dedupKey
                );
                NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
                    .organizationId(orgId)
                    .actorUserId(actor.getId())
                    .actorName(actor.getFullName())
                    .actorRole(principal.getAuthorities().toString())
                    .action("TASK_REASSIGNED")
                    .entityType("TASK")
                    .entityId(task.getId().toString())
                    .entityDisplay(task.getTaskNumber() + " - " + task.getTitle())
                    .outcome(AuditOutcome.SUCCESS)
                    .newState("assignedTo=" + target.getEmail())
                    .reason(request.notes())
                    .build());
            }
            case "RELEASE" -> {
                boolean isAssignee = task.getAssignedUser() != null && task.getAssignedUser().getId().equals(actor.getId());
                if (!isAssignee && !isAdminOrManager(principal)) {
                    throw new AccessDeniedException("Only the assignee or a manager/admin can release this task");
                }
                if (task.getAssignedRole() == null) {
                    throw new BadRequestException("Cannot release a user-only task with no fallback role queue");
                }
                task.setAssignedUser(null);
                task.setStatus(TaskStatus.PENDING);
                taskRepository.save(task);
                recordAssignment(task, null, task.getAssignedRole(), actor, "RELEASED", request.notes(), now);
                recordActivity(task, actor, "TASK_RELEASED", "Released back to role queue by " + actor.getFullName());
            }
            default -> throw new BadRequestException("Unsupported assignment action: " + action);
        }

        slaLifecycleService.updateAssignedUser(task);
        return getTask(principal, taskId);
    }

    @Transactional
    public TaskDetailResponse updateTaskStatus(
        CustomUserDetails principal,
        UUID taskId,
        UpdateTaskStatusRequest request
    ) {
        WorkflowTask task = loadAuthorizedTask(principal, taskId);
        if (!OPEN_STATUSES.contains(task.getStatus())) {
            throw new BadRequestException("Cannot update status of a closed task (" + task.getStatus() + ")");
        }

        boolean isAssignee = task.getAssignedUser() != null && task.getAssignedUser().getId().equals(principal.getId());
        if (!isAssignee && !isAdminOrManager(principal)) {
            throw new AccessDeniedException("Only the assigned user or a manager/admin can update task status");
        }

        TaskStatus nextStatus = request.status();
        if (nextStatus != TaskStatus.PENDING && nextStatus != TaskStatus.IN_PROGRESS) {
            throw new BadRequestException(
                "In Phase 7 only PENDING and IN_PROGRESS transitions are allowed; approval decisions belong to Phase 8"
            );
        }

        User actor = userRepository.findById(NullSafe.uuid(principal.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        TaskStatus prev = task.getStatus();
        task.setStatus(nextStatus);
        taskRepository.save(task);

        recordActivity(task, actor, "STATUS_CHANGED",
            "Status changed from " + prev + " to " + nextStatus
            + (request.notes() != null ? " - " + request.notes() : ""));

        return getTask(principal, taskId);
    }

    @Transactional(readOnly = true)
    public List<ActivityResponseDto> getTaskHistory(CustomUserDetails principal, UUID taskId) {
        WorkflowTask task = loadAuthorizedTask(principal, taskId);
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        return activityRepository.findByTaskIdAndOrgOrderByOccurredAtAsc(task.getId(), orgId).stream()
            .map(a -> new ActivityResponseDto(
                a.getId(),
                a.getActor() != null ? a.getActor().getId() : null,
                a.getActor() != null ? a.getActor().getFullName() : "System",
                a.getAction(),
                a.getDetails(),
                a.getOccurredAt()
            ))
            .toList();
    }

    @Transactional
    public CommentResponseDto addComment(CustomUserDetails principal, UUID taskId, CommentRequestDto request) {
        WorkflowTask task = loadAuthorizedTask(principal, taskId);
        User author = userRepository.findById(NullSafe.uuid(principal.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        TaskComment comment = new TaskComment();
        comment.setTask(task);
        comment.setOrganizationId(task.getOrganizationId());
        comment.setAuthor(author);
        comment.setBody(request.body());
        comment = commentRepository.save(comment);

        recordActivity(task, author, "COMMENT_ADDED", "Added a comment");

        return new CommentResponseDto(
            comment.getId(), author.getId(), author.getFullName(),
            comment.getBody(), comment.getCreatedAt(), comment.getUpdatedAt()
        );
    }

    @Transactional
    public CommentResponseDto updateComment(
        CustomUserDetails principal,
        UUID taskId,
        UUID commentId,
        CommentRequestDto request
    ) {
        loadAuthorizedTask(principal, taskId);
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        TaskComment comment = commentRepository.findByIdAndTaskIdAndOrganizationId(commentId, taskId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Comment not found"));
        if (!comment.getAuthor().getId().equals(principal.getId())) {
            throw new AccessDeniedException("You can only edit your own comments");
        }
        comment.setBody(request.body());
        comment = commentRepository.save(comment);
        return new CommentResponseDto(
            comment.getId(), comment.getAuthor().getId(), comment.getAuthor().getFullName(),
            comment.getBody(), comment.getCreatedAt(), comment.getUpdatedAt()
        );
    }

    @Transactional(readOnly = true)
    public TaskStatsResponse getTaskStats(CustomUserDetails principal) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        UUID userId = NullSafe.uuid(principal.getId());
        Instant now = Instant.now();
        Set<RoleName> roles = parseRoles(principal);

        long myPending = taskRepository.countByOrganizationIdAndAssignedUserIdAndStatusIn(
            orgId, userId, List.of(TaskStatus.PENDING));
        long myInProgress = taskRepository.countByOrganizationIdAndAssignedUserIdAndStatusIn(
            orgId, userId, List.of(TaskStatus.IN_PROGRESS));
        long eligibleUnassigned = taskRepository.countEligibleUnassignedForUser(
            orgId, OPEN_STATUSES, roles, principal.getDepartmentId());
        long highPriority = taskRepository.countByOrganizationIdAndAssignedUserIdAndPriorityInAndStatusIn(
            orgId, userId, List.of(TaskPriority.HIGH, TaskPriority.URGENT), OPEN_STATUSES);
        long overdue = isAdminOrManager(principal)
            ? taskRepository.countOverdueInOrg(orgId, OPEN_STATUSES, now)
            : taskRepository.countOverdueForUser(orgId, userId, OPEN_STATUSES, now);
        long completedByMe = taskRepository.countByOrganizationIdAndAssignedUserIdAndStatusIn(
            orgId, userId, List.of(TaskStatus.COMPLETED));
        long totalOpen = isAdminOrManager(principal)
            ? taskRepository.countByOrganizationIdAndStatusIn(orgId, OPEN_STATUSES)
            : myPending + myInProgress + eligibleUnassigned;

        return new TaskStatsResponse(
            totalOpen, myPending, myInProgress, eligibleUnassigned, highPriority, overdue, completedByMe
        );
    }

    public List<TaskSummaryResponse> listTasksForRequest(UUID requestId, UUID orgId) {
        return taskRepository.findByRequestIdAndOrganizationIdOrderByCreatedAtAsc(requestId, orgId)
            .stream()
            .map(this::toSummary)
            .toList();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private WorkflowTask loadAuthorizedTask(CustomUserDetails principal, UUID taskId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        WorkflowTask task = taskRepository.findByIdAndOrganizationIdWithDetails(taskId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Task not found"));

        if (isAdminOrManager(principal)) {
            return task;
        }
        boolean isAssignedUser = task.getAssignedUser() != null
            && task.getAssignedUser().getId().equals(principal.getId());
        if (isAssignedUser || isEligibleForUnassignedTask(principal, task)) {
            return task;
        }
        throw new AccessDeniedException("You do not have permission to access this task");
    }

    private boolean isEligibleForUnassignedTask(CustomUserDetails principal, WorkflowTask task) {
        if (task.getAssignedUser() != null || task.getAssignedRole() == null) {
            return false;
        }
        boolean hasRole = principal.getRoleNames().contains(task.getAssignedRole().getName().name());
        if (!hasRole) {
            return false;
        }
        return task.getAssignedDepartment() == null
            || task.getAssignedDepartment().getId().equals(principal.getDepartmentId());
    }

    private boolean isAdminOrManager(CustomUserDetails principal) {
        return principal.getRoleNames().contains("ADMIN") || principal.getRoleNames().contains("MANAGER");
    }

    private Set<RoleName> parseRoles(CustomUserDetails principal) {
        Set<RoleName> set = principal.getRoleNames().stream()
            .map(RoleName::valueOf)
            .collect(Collectors.toCollection(() -> EnumSet.noneOf(RoleName.class)));
        return set.isEmpty() ? EnumSet.of(RoleName.REQUESTER) : set;
    }

    private String normalizeInboxMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return null;
        }
        String upper = mode.trim().toUpperCase();
        return switch (upper) {
            case "ASSIGNED", "UNASSIGNED", "COMPLETED", "OVERDUE" -> upper;
            default -> null;
        };
    }

    private Map<String, Object> loadInstanceFormData(UUID instanceId) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (WorkflowInstanceData row : instanceDataRepository.findByInstanceId(instanceId)) {
            map.put(row.getFieldKey(), row.getFieldValue());
        }
        return map;
    }

    private void publishTaskAssignedEvent(WorkflowTask task, User assignee, NotificationType type, String dedupKey) {
        if (assignee == null) {
            return;
        }
        String reqNum = task.getRequest() != null ? task.getRequest().getRequestNumber() : "";
        String titlePrefix = type == NotificationType.TASK_REASSIGNED ? "Task reassigned: " : "New task assigned: ";
        String effectiveDedupKey = (dedupKey != null && !dedupKey.isBlank())
            ? dedupKey
            : (type == NotificationType.TASK_REASSIGNED
                ? "task-reassigned:" + task.getId() + ":" + assignee.getId()
                : "task-assigned:" + task.getId() + ":" + assignee.getId());
        NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
            .organizationId(task.getOrganizationId())
            .recipientUserId(assignee.getId())
            .recipientEmail(assignee.getEmail())
            .recipientName(assignee.getFullName())
            .type(type)
            .priority(task.getPriority() == TaskPriority.URGENT || task.getPriority() == TaskPriority.HIGH
                ? NotificationPriority.HIGH : NotificationPriority.NORMAL)
            .title(titlePrefix + task.getTaskNumber())
            .message("You have a task awaiting action: \"" + task.getTitle() + "\""
                + (reqNum.isEmpty() ? "." : " (Request " + reqNum + ")."))
            .relatedRequestId(task.getRequest() != null ? task.getRequest().getId() : null)
            .relatedTaskId(task.getId())
            .actionUrl("/pages/task-detail.html?id=" + task.getId())
            .emailTemplate("TASK_ASSIGNED")
            .emailSubject("[FlowForge] Task Assigned: " + task.getTaskNumber())
            .dedupKey(effectiveDedupKey)
            .sendEmail(true)
            .build());
    }

    private TaskAssignment recordAssignment(
        WorkflowTask task,
        User assigneeUser,
        com.flowforge.user.Role assigneeRole,
        User assignedBy,
        String action,
        String notes,
        Instant at
    ) {
        TaskAssignment assignment = new TaskAssignment();
        assignment.setTask(task);
        assignment.setOrganizationId(task.getOrganizationId());
        assignment.setAssigneeUser(assigneeUser);
        assignment.setAssigneeRole(assigneeRole);
        assignment.setAssignedBy(assignedBy);
        assignment.setAction(action);
        assignment.setNotes(notes);
        assignment.setAssignedAt(at);
        return assignmentRepository.save(assignment);
    }

    private void recordActivity(WorkflowTask task, User actor, String action, String details) {
        TaskActivity act = new TaskActivity();
        act.setTask(task);
        act.setOrganizationId(task.getOrganizationId());
        act.setActor(actor);
        act.setAction(action);
        act.setDetails(details);
        act.setOccurredAt(Instant.now());
        activityRepository.save(act);
    }

    public TaskSummaryResponse toSummary(WorkflowTask t) {
        boolean overdue = t.getDueAt() != null
            && t.getDueAt().isBefore(Instant.now())
            && OPEN_STATUSES.contains(t.getStatus());
        ServiceRequest req = t.getRequest();
        return new TaskSummaryResponse(
            t.getId(),
            t.getTaskNumber(),
            req != null ? req.getId() : null,
            req != null ? req.getRequestNumber() : null,
            req != null ? req.getTitle() : null,
            t.getWorkflowInstance().getWorkflow().getId(),
            t.getWorkflowInstance().getWorkflow().getName(),
            t.getWorkflowInstance().getId(),
            t.getWorkflowStep().getId(),
            t.getWorkflowStep().getName(),
            t.getAssignedUser() != null ? t.getAssignedUser().getId() : null,
            t.getAssignedUser() != null ? t.getAssignedUser().getFullName() : null,
            t.getAssignedRole() != null ? t.getAssignedRole().getName().name() : null,
            t.getAssignedDepartment() != null ? t.getAssignedDepartment().getId() : null,
            t.getAssignedDepartment() != null ? t.getAssignedDepartment().getName() : null,
            t.getTitle(),
            t.getTaskType(),
            t.getPriority(),
            t.getStatus(),
            t.getDueAt(),
            overdue,
            t.getAssignedAt(),
            t.getCompletedAt(),
            t.getCreatedAt()
        );
    }

    private TaskAssignmentDto toAssignmentDto(TaskAssignment a) {
        return new TaskAssignmentDto(
            a.getId(),
            a.getAssigneeUser() != null ? a.getAssigneeUser().getId() : null,
            a.getAssigneeUser() != null ? a.getAssigneeUser().getFullName() : null,
            a.getAssigneeRole() != null ? a.getAssigneeRole().getName().name() : null,
            a.getAssignedBy() != null ? a.getAssignedBy().getId() : null,
            a.getAssignedBy() != null ? a.getAssignedBy().getFullName() : "System",
            a.getAction(),
            a.getNotes(),
            a.getAssignedAt()
        );
    }

    private TaskDetailResponse toDetail(
        WorkflowTask t,
        Map<String, Object> formData,
        List<TaskAssignmentDto> assignments,
        List<ActivityResponseDto> activity,
        List<CommentResponseDto> comments
    ) {
        boolean overdue = t.getDueAt() != null
            && t.getDueAt().isBefore(Instant.now())
            && OPEN_STATUSES.contains(t.getStatus());
        ServiceRequest req = t.getRequest();
        return new TaskDetailResponse(
            t.getId(),
            t.getTaskNumber(),
            t.getOrganizationId(),
            req != null ? req.getId() : null,
            req != null ? req.getRequestNumber() : null,
            req != null ? req.getTitle() : null,
            req != null ? req.getRequester().getFullName() : t.getWorkflowInstance().getInitiatedBy().getFullName(),
            t.getAssignedDepartment() != null
                ? t.getAssignedDepartment().getName()
                : (req != null && req.getDepartment() != null ? req.getDepartment().getName() : null),
            t.getWorkflowInstance().getWorkflow().getId(),
            t.getWorkflowInstance().getWorkflow().getName(),
            t.getWorkflowInstance().getId(),
            t.getWorkflowStep().getId(),
            t.getWorkflowStep().getStepKey(),
            t.getWorkflowStep().getName(),
            t.getWorkflowStep().getDescription(),
            t.getAssignedUser() != null ? t.getAssignedUser().getId() : null,
            t.getAssignedUser() != null ? t.getAssignedUser().getFullName() : null,
            t.getAssignedRole() != null ? t.getAssignedRole().getName().name() : null,
            t.getAssignedDepartment() != null ? t.getAssignedDepartment().getId() : null,
            t.getAssignedDepartment() != null ? t.getAssignedDepartment().getName() : null,
            t.getTitle(),
            t.getDescription(),
            t.getTaskType(),
            t.getPriority(),
            t.getStatus(),
            t.getDueAt(),
            overdue,
            t.getAssignedAt(),
            t.getCompletedAt(),
            t.getCreatedAt(),
            t.getUpdatedAt(),
            formData,
            assignments,
            activity,
            comments
        );
    }
}


