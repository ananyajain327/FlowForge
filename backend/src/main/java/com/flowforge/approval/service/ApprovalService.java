package com.flowforge.approval.service;

import com.flowforge.approval.ApprovalDecision;
import com.flowforge.approval.PolicyExecutionStatus;
import com.flowforge.approval.dto.ApprovalRecordDto;
import com.flowforge.approval.dto.ApproveTaskRequest;
import com.flowforge.approval.dto.DelegateTaskRequest;
import com.flowforge.approval.dto.DelegationRecordDto;
import com.flowforge.approval.dto.RejectTaskRequest;
import com.flowforge.approval.dto.RequestInfoRequest;
import com.flowforge.approval.dto.RequestRevisionDto;
import com.flowforge.approval.dto.ResubmitRequestDto;
import com.flowforge.approval.dto.SendBackRequest;
import com.flowforge.approval.dto.TaskApprovalDetailsResponse;
import com.flowforge.approval.entity.ApprovalDelegation;
import com.flowforge.approval.entity.ApprovalPolicyExecution;
import com.flowforge.approval.entity.ApprovalRecord;
import com.flowforge.approval.entity.RequestRevision;
import com.flowforge.approval.repository.ApprovalDelegationRepository;
import com.flowforge.approval.repository.ApprovalPolicyExecutionRepository;
import com.flowforge.approval.repository.ApprovalRecordRepository;
import com.flowforge.approval.repository.RequestRevisionRepository;
import com.flowforge.audit.AuditOutcome;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ConflictException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.util.NullSafe;
import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import com.flowforge.request.RequestStatus;
import com.flowforge.request.entity.RequestActivity;
import com.flowforge.request.entity.ServiceRequest;
import com.flowforge.request.repository.RequestActivityRepository;
import com.flowforge.request.repository.ServiceRequestRepository;
import com.flowforge.security.AuthorizationService;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.sla.service.SlaLifecycleService;
import com.flowforge.task.TaskStatus;
import com.flowforge.task.TaskType;
import com.flowforge.task.entity.TaskActivity;
import com.flowforge.task.entity.TaskAssignment;
import com.flowforge.task.entity.WorkflowTask;
import com.flowforge.task.repository.TaskActivityRepository;
import com.flowforge.task.repository.TaskAssignmentRepository;
import com.flowforge.task.repository.WorkflowTaskRepository;
import com.flowforge.task.service.TaskService;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.ApprovalPolicy;
import com.flowforge.workflow.WorkflowJsonMapper;
import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflowengine.ExecutionEventType;
import com.flowforge.workflowengine.InstanceStatus;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import com.flowforge.workflowengine.entity.WorkflowInstanceData;
import com.flowforge.workflowengine.repository.WorkflowInstanceDataRepository;
import com.flowforge.workflowengine.repository.WorkflowInstanceRepository;
import com.flowforge.workflowengine.service.WorkflowExecutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ApprovalService {

    private static final List<ApprovalDecision> TERMINAL_TASK_DECISIONS = List.of(
        ApprovalDecision.APPROVED,
        ApprovalDecision.REJECTED,
        ApprovalDecision.SENT_BACK
    );

    private final WorkflowTaskRepository taskRepository;
    private final WorkflowInstanceRepository instanceRepository;
    private final TaskAssignmentRepository taskAssignmentRepository;
    private final TaskActivityRepository taskActivityRepository;
    private final ServiceRequestRepository requestRepository;
    private final RequestActivityRepository requestActivityRepository;
    private final ApprovalRecordRepository approvalRecordRepository;
    private final ApprovalDelegationRepository delegationRepository;
    private final ApprovalPolicyExecutionRepository policyExecutionRepository;
    private final RequestRevisionRepository revisionRepository;
    private final WorkflowInstanceDataRepository instanceDataRepository;
    private final UserRepository userRepository;
    private final WorkflowExecutionService workflowExecutionService;
    private final TaskService taskService;
    private final SlaLifecycleService slaLifecycleService;
    private final WorkflowJsonMapper workflowJsonMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final AuthorizationService authorizationService;
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TaskApprovalDetailsResponse approveTask(
        CustomUserDetails principal,
        UUID taskId,
        ApproveTaskRequest req
    ) {
        WorkflowTask task = loadActionableApprovalTask(principal, taskId);
        User actor = loadActor(principal);
        enforceSelfApprovalRule(task, actor);
        preventDuplicateDecision(task);

        Instant now = Instant.now();
        task.setAssignedUser(actor);
        task.setStatus(TaskStatus.COMPLETED);
        task.setCompletedAt(now);
        taskRepository.save(task);
        slaLifecycleService.completeSlaForTask(task);

        recordTaskActivity(task, actor, "TASK_APPROVED",
            req != null && req.comments() != null ? "Approved: " + req.comments() : "Approved by " + actor.getFullName());

        ApprovalRecord record = buildRecord(
            task, actor, ApprovalDecision.APPROVED,
            req != null ? req.comments() : null,
            null,
            req != null && req.internalOnly(),
            now
        );
        saveTerminalDecision(record);

        publishApprovalAudit(task, actor, principal, "APPROVED", req != null ? req.comments() : null);
        if (task.getRequest() != null && task.getRequest().getRequester() != null) {
            ServiceRequest sr = task.getRequest();
            NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
                .organizationId(sr.getOrganizationId())
                .recipientUserId(sr.getRequester().getId())
                .recipientEmail(sr.getRequester().getEmail())
                .recipientName(sr.getRequester().getFullName())
                .type(NotificationType.REQUEST_APPROVED)
                .priority(NotificationPriority.NORMAL)
                .title("Task approved: " + sr.getRequestNumber())
                .message(actor.getFullName() + " approved \"" + task.getTitle() + "\" for request " + sr.getRequestNumber() + ".")
                .relatedRequestId(sr.getId())
                .relatedTaskId(task.getId())
                .actionUrl("/pages/request-detail.html?id=" + sr.getId())
                .emailTemplate("REQUEST_STATUS_UPDATE")
                .emailSubject("[FlowForge] Approved: " + sr.getRequestNumber())
                .dedupKey("task-approved:" + task.getId() + ":" + actor.getId())
                .sendEmail(true)
                .build());
        }

        WorkflowInstance instance = task.getWorkflowInstance();
        WorkflowStep step = task.getWorkflowStep();
        ApprovalPolicyExecution policyExec = getOrInitPolicyExecution(instance, step);

        policyExec.setApprovedCount(policyExec.getApprovedCount() + 1);
        policyExec.setUpdatedAt(now);

        ApprovalPolicy policy = policyExec.getPolicy();
        boolean satisfied = policy == ApprovalPolicy.ANY_ONE
            || policyExec.getApprovedCount() >= policyExec.getRequiredCount();

        if (satisfied) {
            policyExec.setStatus(PolicyExecutionStatus.SATISFIED);
            policyExecutionRepository.save(policyExec);
            taskService.cancelOpenTasksForInstance(
                instance.getId(), actor, "Approval step satisfied under policy " + policy);
            workflowExecutionService.advanceAfterApproval(
                instance.getId(), step.getId(), actor, req != null ? req.comments() : null);
        } else {
            if (policy == ApprovalPolicy.SEQUENTIAL) {
                int nextIdx = policyExec.getCurrentSequenceIndex() + 1;
                policyExec.setCurrentSequenceIndex(nextIdx);
                List<String> approverIds = workflowJsonMapper.readStringList(policyExec.getApproverIdsJson());
                if (nextIdx < approverIds.size()) {
                    UUID nextUserId = UUID.fromString(approverIds.get(nextIdx));
                    User nextApprover = userRepository.findByIdAndOrganizationId(nextUserId, instance.getOrganizationId())
                        .orElseThrow(() -> new BadRequestException("Next sequential approver not found"));
                    taskService.createTaskForSpecificApprover(instance, step, task.getRequest(), nextApprover, nextIdx);
                }
            }
            policyExecutionRepository.save(policyExec);
        }

        return getTaskApprovalDetails(principal, taskId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TaskApprovalDetailsResponse rejectTask(
        CustomUserDetails principal,
        UUID taskId,
        RejectTaskRequest req
    ) {
        WorkflowTask task = loadActionableApprovalTask(principal, taskId);
        User actor = loadActor(principal);
        preventDuplicateDecision(task);

        Instant now = Instant.now();
        task.setAssignedUser(actor);
        task.setStatus(TaskStatus.COMPLETED);
        task.setCompletedAt(now);
        taskRepository.save(task);
        slaLifecycleService.completeSlaForTask(task);
        recordTaskActivity(task, actor, "TASK_REJECTED", "Rejected: " + req.reason());

        saveTerminalDecision(buildRecord(
            task, actor, ApprovalDecision.REJECTED, req.comments(), req.reason(), req.internalOnly(), now));

        WorkflowInstance instance = task.getWorkflowInstance();
        WorkflowStep step = task.getWorkflowStep();
        ApprovalPolicyExecution policyExec = getOrInitPolicyExecution(instance, step);
        policyExec.setRejectedCount(policyExec.getRejectedCount() + 1);
        policyExec.setStatus(PolicyExecutionStatus.REJECTED);
        policyExec.setUpdatedAt(now);
        policyExecutionRepository.save(policyExec);

        taskService.cancelOpenTasksForInstance(instance.getId(), actor, "Rejected: " + req.reason());
        workflowExecutionService.rejectWorkflow(instance.getId(), step.getId(), actor, req.reason());

        if (task.getRequest() != null) {
            ServiceRequest sr = task.getRequest();
            sr.setStatus(RequestStatus.REJECTED);
            sr.setCompletedAt(now);
            requestRepository.save(sr);
            recordRequestActivity(sr, actor, "REQUEST_REJECTED", "Rejected by " + actor.getFullName() + ": " + req.reason());
            if (sr.getRequester() != null) {
                NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
                    .organizationId(sr.getOrganizationId())
                    .recipientUserId(sr.getRequester().getId())
                    .recipientEmail(sr.getRequester().getEmail())
                    .recipientName(sr.getRequester().getFullName())
                    .type(NotificationType.REQUEST_REJECTED)
                    .priority(NotificationPriority.HIGH)
                    .title("Request rejected: " + sr.getRequestNumber())
                    .message("Your request \"" + sr.getTitle() + "\" was rejected by " + actor.getFullName() + ". Reason: " + req.reason())
                    .relatedRequestId(sr.getId())
                    .relatedTaskId(task.getId())
                    .actionUrl("/pages/request-detail.html?id=" + sr.getId())
                    .emailTemplate("REQUEST_REJECTED")
                    .emailSubject("[FlowForge] Request Rejected: " + sr.getRequestNumber())
                    .dedupKey("req-rejected:" + sr.getId() + ":" + task.getId())
                    .sendEmail(true)
                    .build());
            }
        }
        publishApprovalAudit(task, actor, principal, "REJECTED", req.reason());

        return getTaskApprovalDetails(principal, taskId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TaskApprovalDetailsResponse sendBackTask(
        CustomUserDetails principal,
        UUID taskId,
        SendBackRequest req
    ) {
        WorkflowTask task = loadActionableApprovalTask(principal, taskId);
        User actor = loadActor(principal);
        preventDuplicateDecision(task);

        Instant now = Instant.now();
        task.setAssignedUser(actor);
        task.setStatus(TaskStatus.COMPLETED);
        task.setCompletedAt(now);
        taskRepository.save(task);
        slaLifecycleService.completeSlaForTask(task);
        recordTaskActivity(task, actor, "TASK_SENT_BACK", "Sent back: " + req.reason());

        saveTerminalDecision(buildRecord(
            task, actor, ApprovalDecision.SENT_BACK, req.comments(), req.reason(), false, now));

        WorkflowInstance instance = task.getWorkflowInstance();
        WorkflowStep step = task.getWorkflowStep();
        ApprovalPolicyExecution policyExec = getOrInitPolicyExecution(instance, step);
        policyExec.setStatus(PolicyExecutionStatus.SENT_BACK);
        policyExec.setUpdatedAt(now);
        policyExecutionRepository.save(policyExec);

        taskService.cancelOpenTasksForInstance(instance.getId(), actor, "Sent back for changes: " + req.reason());

        workflowExecutionService.recordApprovalLifecycleEvent(
            instance.getId(), ExecutionEventType.SENT_BACK, step, actor,
            "Sent back by " + actor.getFullName() + ": " + req.reason());

        if (task.getRequest() != null) {
            ServiceRequest sr = task.getRequest();
            saveRevisionSnapshot(sr, sr.getRequester(), loadInstanceFormData(instance.getId()),
                "Snapshot before send-back: " + req.reason());
            sr.setStatus(RequestStatus.CHANGES_REQUESTED);
            requestRepository.save(sr);
            recordRequestActivity(sr, actor, "SENT_BACK", "Sent back for changes: " + req.reason());
            if (sr.getRequester() != null) {
                NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
                    .organizationId(sr.getOrganizationId())
                    .recipientUserId(sr.getRequester().getId())
                    .recipientEmail(sr.getRequester().getEmail())
                    .recipientName(sr.getRequester().getFullName())
                    .type(NotificationType.REQUEST_SENT_BACK)
                    .priority(NotificationPriority.HIGH)
                    .title("Corrections requested: " + sr.getRequestNumber())
                    .message(actor.getFullName() + " sent back \"" + sr.getTitle() + "\" for corrections: " + req.reason())
                    .relatedRequestId(sr.getId())
                    .relatedTaskId(task.getId())
                    .actionUrl("/pages/request-detail.html?id=" + sr.getId())
                    .emailTemplate("CORRECTIONS_REQUESTED")
                    .emailSubject("[FlowForge] Corrections Requested: " + sr.getRequestNumber())
                    .dedupKey("req-sentback:" + sr.getId() + ":" + task.getId())
                    .sendEmail(true)
                    .build());
            }
        }
        publishApprovalAudit(task, actor, principal, "SENT_BACK", req.reason());

        return getTaskApprovalDetails(principal, taskId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TaskApprovalDetailsResponse delegateTask(
        CustomUserDetails principal,
        UUID taskId,
        DelegateTaskRequest req
    ) {
        WorkflowTask task = loadActionableApprovalTask(principal, taskId);
        if (!task.getWorkflowStep().isAllowReassignment()) {
            throw new BadRequestException("Delegation is not permitted for this workflow step");
        }

        User actor = loadActor(principal);
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());

        if (req.targetUserId().equals(actor.getId())) {
            throw new BadRequestException("Cannot delegate a task to yourself");
        }
        User target = userRepository.findByIdAndOrganizationId(req.targetUserId(), orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Target user not found in your organization"));
        if (!target.isActive()) {
            throw new BadRequestException("Cannot delegate task to an inactive user");
        }
        if (delegationRepository.existsByTaskIdAndToUserId(task.getId(), target.getId())) {
            throw new BadRequestException("Delegation loop detected: task was already delegated to this user");
        }
        if (task.getAssignedRole() != null) {
            String requiredRole = task.getAssignedRole().getName().name();
            boolean hasRole = target.getRoles().stream()
                .anyMatch(r -> r.getName().name().equals(requiredRole) || r.getName().name().equals("ADMIN"));
            if (!hasRole) {
                throw new BadRequestException(
                    "Target user does not hold required role (" + requiredRole + ") for this task");
            }
        }

        Instant now = Instant.now();
        task.setAssignedUser(target);
        task.setAssignedAt(now);
        taskRepository.save(task);
        slaLifecycleService.updateAssignedUser(task);

        ApprovalDelegation del = new ApprovalDelegation();
        del.setOrganizationId(orgId);
        del.setTask(task);
        del.setFromUser(actor);
        del.setToUser(target);
        del.setReason(req.reason());
        del.setDelegatedAt(now);
        del = delegationRepository.save(del);

        ApprovalRecord rec = buildRecord(task, actor, ApprovalDecision.DELEGATED, null, req.reason(), false, now);
        rec.setDelegatedFrom(actor);
        rec.setDelegatedTo(target);
        ApprovalRecord delegationRecord = approvalRecordRepository.save(rec);

        TaskAssignment assignment = new TaskAssignment();
        assignment.setTask(task);
        assignment.setOrganizationId(orgId);
        assignment.setAssigneeUser(target);
        assignment.setAssigneeRole(task.getAssignedRole());
        assignment.setAssignedBy(actor);
        assignment.setAction("DELEGATED");
        assignment.setNotes(req.reason());
        assignment.setAssignedAt(now);
        taskAssignmentRepository.save(assignment);

        recordTaskActivity(task, actor, "TASK_DELEGATED",
            "Delegated from " + actor.getFullName() + " to " + target.getFullName());

        NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
            .organizationId(orgId)
            .recipientUserId(target.getId())
            .recipientEmail(target.getEmail())
            .recipientName(target.getFullName())
            .type(NotificationType.TASK_DELEGATED)
            .priority(NotificationPriority.HIGH)
            .title("Task delegated to you: " + task.getTaskNumber())
            .message(actor.getFullName() + " delegated \"" + task.getTitle() + "\" to you. Reason: " + req.reason())
            .relatedRequestId(task.getRequest() != null ? task.getRequest().getId() : null)
            .relatedTaskId(task.getId())
            .actionUrl("/pages/task-detail.html?id=" + task.getId())
            .emailTemplate("TASK_ASSIGNED")
            .emailSubject("[FlowForge] Task Delegated: " + task.getTaskNumber())
            .dedupKey("task-delegated:" + delegationRecord.getId())
            .sendEmail(true)
            .build());
        publishApprovalAudit(task, actor, principal, "DELEGATED", "Delegated to " + target.getEmail() + ": " + req.reason());

        return getTaskApprovalDetails(principal, taskId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TaskApprovalDetailsResponse requestInformation(
        CustomUserDetails principal,
        UUID taskId,
        RequestInfoRequest req
    ) {
        WorkflowTask task = loadActionableApprovalTask(principal, taskId);
        User actor = loadActor(principal);
        Instant now = Instant.now();

        ApprovalRecord infoRequestRecord = approvalRecordRepository.save(Objects.requireNonNull(buildRecord(
            task, actor, ApprovalDecision.INFORMATION_REQUESTED, req.comments(), req.reason(), false, now)));

        WorkflowInstance instance = task.getWorkflowInstance();
        WorkflowStep step = task.getWorkflowStep();
        ApprovalPolicyExecution policyExec = getOrInitPolicyExecution(instance, step);
        policyExec.setStatus(PolicyExecutionStatus.PAUSED_FOR_INFO);
        policyExec.setUpdatedAt(now);
        policyExecutionRepository.save(policyExec);

        recordTaskActivity(task, actor, "INFORMATION_REQUESTED", "Requested info: " + req.reason());
        slaLifecycleService.pauseSlaForInstance(instance.getId(), req.reason());
        workflowExecutionService.recordApprovalLifecycleEvent(
            instance.getId(), ExecutionEventType.INFORMATION_REQUESTED, step, actor,
            "Information requested by " + actor.getFullName() + ": " + req.reason());

        User requester = task.getRequest() != null ? task.getRequest().getRequester() : instance.getInitiatedBy();
        taskService.createActionRequiredTaskForRequester(
            instance,
            step,
            task.getRequest(),
            requester,
            "Provide Information — " + (task.getRequest() != null ? task.getRequest().getTitle() : step.getName()),
            req.reason()
        );

        if (task.getRequest() != null) {
            ServiceRequest sr = task.getRequest();
            sr.setStatus(RequestStatus.INFORMATION_REQUESTED);
            requestRepository.save(sr);
            recordRequestActivity(sr, actor, "INFORMATION_REQUESTED", "Information requested: " + req.reason());
            if (sr.getRequester() != null) {
                NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
                    .organizationId(sr.getOrganizationId())
                    .recipientUserId(sr.getRequester().getId())
                    .recipientEmail(sr.getRequester().getEmail())
                    .recipientName(sr.getRequester().getFullName())
                    .type(NotificationType.REQUEST_INFORMATION_REQUIRED)
                    .priority(NotificationPriority.HIGH)
                    .title("Additional information required: " + sr.getRequestNumber())
                    .message(actor.getFullName() + " requested additional information for \"" + sr.getTitle() + "\": " + req.reason())
                    .relatedRequestId(sr.getId())
                    .relatedTaskId(task.getId())
                    .actionUrl("/pages/request-detail.html?id=" + sr.getId())
                    .emailTemplate("CORRECTIONS_REQUESTED")
                    .emailSubject("[FlowForge] Information Required: " + sr.getRequestNumber())
                    .dedupKey("req-info:" + infoRequestRecord.getId())
                    .sendEmail(true)
                    .build());
            }
        }
        publishApprovalAudit(task, actor, principal, "INFO_REQUESTED", req.reason());

        return getTaskApprovalDetails(principal, taskId);
    }

    @Transactional
    public void resubmitRequest(CustomUserDetails principal, UUID requestId, ResubmitRequestDto dto) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        ServiceRequest sr = requestRepository.findByIdAndOrganizationIdWithDetails(requestId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Request not found"));

        boolean isOwner = sr.getRequester().getId().equals(principal.getId());
        boolean isAdmin = principal.getRoleNames().contains("ADMIN");
        if (!isOwner && !isAdmin) {
            throw new AccessDeniedException("Only the requester or an administrator can resubmit this request");
        }

        if (sr.getStatus() != RequestStatus.CHANGES_REQUESTED
            && sr.getStatus() != RequestStatus.INFORMATION_REQUESTED) {
            throw new BadRequestException(
                "Only requests with CHANGES_REQUESTED or INFORMATION_REQUESTED status can be resubmitted");
        }

        User actor = loadActor(principal);
        WorkflowInstance instance = sr.getWorkflowInstance();
        if (instance == null || instance.getStatus() != InstanceStatus.WAITING_FOR_APPROVAL) {
            throw new BadRequestException("Associated workflow instance is not in a resumable state");
        }

        boolean wasSentBack = sr.getStatus() == RequestStatus.CHANGES_REQUESTED;
        Map<String, Object> mergedFormData = new LinkedHashMap<>(loadInstanceFormData(instance.getId()));
        if (dto != null && dto.formData() != null) {
            mergedFormData.putAll(dto.formData());
        }

        saveRevisionSnapshot(sr, actor, mergedFormData,
            dto != null && dto.notes() != null ? dto.notes() : "Resubmitted by requester");

        taskService.completeOpenActionRequiredTasks(instance.getId(), actor);

        if (!wasSentBack) {
            slaLifecycleService.resumeSlaForInstance(instance.getId());
        }

        if (!wasSentBack && instance.getCurrentStep() != null) {
            policyExecutionRepository
                .findTopByWorkflowInstanceIdAndWorkflowStepIdOrderByRoundNumberDesc(
                    instance.getId(), instance.getCurrentStep().getId())
                .ifPresent(exec -> {
                    if (exec.getStatus() == PolicyExecutionStatus.PAUSED_FOR_INFO) {
                        exec.setStatus(PolicyExecutionStatus.PENDING);
                        exec.setUpdatedAt(Instant.now());
                        policyExecutionRepository.save(exec);
                    }
                });
        }

        workflowExecutionService.resubmitWorkflow(
            instance.getId(),
            mergedFormData,
            actor,
            dto != null ? dto.notes() : null,
            wasSentBack
        );

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(orgId)
            .actorUserId(actor.getId())
            .actorName(actor.getFullName())
            .actorRole(principal.getAuthorities().toString())
            .departmentId(sr.getDepartment() != null ? sr.getDepartment().getId() : null)
            .departmentName(sr.getDepartment() != null ? sr.getDepartment().getName() : null)
            .action("REQUEST_RESUBMITTED")
            .entityType("REQUEST")
            .entityId(sr.getId().toString())
            .entityDisplay(sr.getRequestNumber() + " - " + sr.getTitle())
            .outcome(AuditOutcome.SUCCESS)
            .reason(dto != null ? dto.notes() : null)
            .newState("WAITING_FOR_APPROVAL")
            .build());

        sr.setStatus(RequestStatus.WAITING_FOR_APPROVAL);
        requestRepository.save(sr);
        recordRequestActivity(sr, actor, "REQUEST_RESUBMITTED",
            dto != null && dto.notes() != null ? "Resubmitted: " + dto.notes() : "Resubmitted by " + actor.getFullName());
    }

    @Transactional(readOnly = true)
    public List<ApprovalRecordDto> getRequestApprovalHistory(CustomUserDetails principal, UUID requestId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        ServiceRequest sr = requestRepository.findByIdAndOrganizationIdWithDetails(requestId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Request not found"));

        List<WorkflowTask> requestTasks = taskRepository.findByRequestIdAndOrganizationIdOrderByCreatedAtAsc(requestId, orgId);
        if (!authorizationService.canViewRequestRevisions(principal, sr, requestTasks)) {
            throw new AccessDeniedException("You do not have permission to view this approval history");
        }

        boolean isPrivileged = authorizationService.isPrivileged(principal);
        boolean isRequester = authorizationService.isRequestOwner(principal, sr);

        return approvalRecordRepository.findByRequestIdAndOrgOrderByDecidedAtAsc(requestId, orgId).stream()
            .filter(r -> {
                // Internal-only notes are never exposed to the plain requester/owner view.
                if (!r.isInternalOnly()) {
                    return true;
                }
                if (isPrivileged) {
                    return true;
                }
                // An assigned/eligible approver (or a participant) may see internal notes for tasks they are related to.
                return requestTasks.stream()
                    .anyMatch(t -> t.getId().equals(r.getTask().getId())
                        && (authorizationService.isTaskAssignedOrEligible(principal, t)
                            || r.getApprover().getId().equals(principal.getId())));
            })
            .map(this::toRecordDto)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<RequestRevisionDto> getRequestRevisions(CustomUserDetails principal, UUID requestId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        ServiceRequest req = requestRepository.findByIdAndOrganizationIdWithDetails(requestId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Request not found"));

        List<WorkflowTask> requestTasks = taskRepository.findByRequestIdAndOrganizationIdOrderByCreatedAtAsc(requestId, orgId);
        if (!authorizationService.canViewRequestRevisions(principal, req, requestTasks)) {
            throw new AccessDeniedException("You do not have permission to view revisions for this request");
        }

        return revisionRepository.findByRequestIdAndOrgOrderByRevisionNumberDesc(requestId, orgId).stream()
            .map(rev -> new RequestRevisionDto(
                rev.getId(),
                rev.getRevisionNumber(),
                rev.getSubmittedBy().getId(),
                rev.getSubmittedBy().getFullName(),
                workflowJsonMapper.readMap(rev.getFormDataJson()),
                rev.getNotes(),
                rev.getCreatedAt()
            ))
            .toList();
    }

    @Transactional(readOnly = true)
    public TaskApprovalDetailsResponse getTaskApprovalDetails(CustomUserDetails principal, UUID taskId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        WorkflowTask task = taskRepository.findByIdAndOrganizationIdWithDetails(taskId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Task not found"));

        ServiceRequest request = task.getRequest();

        List<DelegationRecordDto> delegations = delegationRepository
            .findByTaskIdAndOrgOrderByDelegatedAtAsc(task.getId(), orgId).stream()
            .map(d -> new DelegationRecordDto(
                d.getId(), d.getTask().getId(),
                d.getFromUser().getId(), d.getFromUser().getFullName(),
                d.getToUser().getId(), d.getToUser().getFullName(),
                d.getReason(), d.getDelegatedAt()
            ))
            .toList();

        List<ApprovalRecordDto> rawDecisions = approvalRecordRepository
            .findByTaskIdAndOrgOrderByDecidedAtAsc(task.getId(), orgId).stream()
            .map(this::toRecordDto)
            .toList();

        boolean isParticipant = delegations.stream().anyMatch(
                d -> d.fromUserId().equals(principal.getId()) || d.toUserId().equals(principal.getId()))
            || rawDecisions.stream().anyMatch(d -> d.approverUserId().equals(principal.getId()));

        if (!authorizationService.canViewTaskApprovalDetails(principal, task, request, isParticipant)) {
            throw new AccessDeniedException("You do not have permission to view approval details for this task");
        }

        ApprovalPolicy policy = task.getWorkflowStep().getApprovalPolicy() == null
            ? ApprovalPolicy.ANY_ONE : task.getWorkflowStep().getApprovalPolicy();

        ApprovalPolicyExecution exec = policyExecutionRepository
            .findTopByWorkflowInstanceIdAndWorkflowStepIdOrderByRoundNumberDesc(
                task.getWorkflowInstance().getId(), task.getWorkflowStep().getId())
            .orElse(null);

        boolean canSeeSensitive = authorizationService.canSeeSensitiveApprovalData(principal, task, isParticipant);
        List<ApprovalRecordDto> decisions = rawDecisions.stream()
            .filter(d -> canSeeSensitive || !d.internalOnly())
            .toList();
        List<DelegationRecordDto> visibleDelegations = canSeeSensitive ? delegations : List.of();

        boolean canAct = isTaskActionableByUser(principal, task);

        return new TaskApprovalDetailsResponse(
            task.getId(),
            task.getTaskNumber(),
            task.getStatus(),
            policy,
            exec != null ? exec.getStatus() : PolicyExecutionStatus.PENDING,
            exec != null ? exec.getRequiredCount() : 1,
            exec != null ? exec.getApprovedCount() : 0,
            exec != null ? exec.getRejectedCount() : 0,
            task.getWorkflowStep().isAllowReassignment(),
            canAct,
            decisions,
            visibleDelegations
        );
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private WorkflowTask loadActionableApprovalTask(CustomUserDetails principal, UUID taskId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        UUID instanceId = taskRepository.findWorkflowInstanceIdByIdAndOrganizationId(taskId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        // Serialize all decisions for this workflow instance before locking the task. Sibling
        // approval tasks share one ApprovalPolicyExecution, and reject/send-back cancel those
        // siblings; a consistent instance -> task lock order avoids lost counters and deadlocks.
        instanceRepository.findByIdAndOrganizationIdForUpdate(instanceId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Workflow instance not found"));
        taskRepository.findByIdAndOrganizationIdForUpdate(taskId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        WorkflowTask task = taskRepository.findByIdAndOrganizationIdWithDetails(taskId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Task not found"));

        if (task.getTaskType() != TaskType.APPROVAL) {
            throw new BadRequestException("Approval actions can only be performed on APPROVAL tasks");
        }
        if (task.getStatus() != TaskStatus.PENDING && task.getStatus() != TaskStatus.IN_PROGRESS) {
            throw new BadRequestException("Task is no longer actionable (status: " + task.getStatus() + ")");
        }
        if (task.getWorkflowInstance().getStatus() != InstanceStatus.WAITING_FOR_APPROVAL) {
            throw new BadRequestException("Workflow instance is not waiting for approval");
        }
        if (!isTaskActionableByUser(principal, task)) {
            throw new AccessDeniedException("You are not authorized to act on this approval task");
        }
        return task;
    }

    private boolean isTaskActionableByUser(CustomUserDetails principal, WorkflowTask task) {
        if (task.getStatus() != TaskStatus.PENDING && task.getStatus() != TaskStatus.IN_PROGRESS) {
            return false;
        }
        if (task.getTaskType() != TaskType.APPROVAL) {
            return false;
        }
        return isTaskAssignedOrEligibleForUser(principal, task);
    }

    private boolean isTaskAssignedOrEligibleForUser(CustomUserDetails principal, WorkflowTask task) {
        if (task.getAssignedUser() != null) {
            return task.getAssignedUser().getId().equals(principal.getId());
        }
        if (task.getAssignedRole() != null) {
            boolean hasRole = principal.getRoleNames().contains(task.getAssignedRole().getName().name());
            boolean deptOk = task.getAssignedDepartment() == null
                || task.getAssignedDepartment().getId().equals(principal.getDepartmentId());
            return hasRole && deptOk;
        }
        return false;
    }

    private void enforceSelfApprovalRule(WorkflowTask task, User actor) {
        Map<String, Object> config = workflowJsonMapper.readMap(task.getWorkflowStep().getConfigJson());
        Object allowSelf = config.get("allowSelfApproval");
        if (Boolean.FALSE.equals(allowSelf) || "false".equalsIgnoreCase(String.valueOf(allowSelf))) {
            UUID initiatorId = task.getWorkflowInstance().getInitiatedBy().getId();
            if (initiatorId.equals(actor.getId())) {
                throw new AccessDeniedException("Self-approval is prohibited by this workflow step");
            }
        }
    }

    private void preventDuplicateDecision(WorkflowTask task) {
        if (approvalRecordRepository.existsByTaskIdAndDecisionIn(task.getId(), TERMINAL_TASK_DECISIONS)) {
            throw new ConflictException("A terminal decision has already been recorded for this task");
        }
    }

    /**
     * Persists a terminal approval decision atomically. The DB unique constraint
     * (uq_approvals_task_terminal on task_id + terminal_flag) is the final guard
     * against concurrent double-decisions; we translate its violation to a 409.
     */
    private void saveTerminalDecision(ApprovalRecord record) {
        record.setTerminalFlag(Boolean.TRUE);
        try {
            approvalRecordRepository.saveAndFlush(Objects.requireNonNull(record));
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new ConflictException("A terminal decision has already been recorded for this task");
        }
    }

    private ApprovalPolicyExecution getOrInitPolicyExecution(WorkflowInstance instance, WorkflowStep step) {
        return policyExecutionRepository
            .findTopByWorkflowInstanceIdAndWorkflowStepIdOrderByRoundNumberDesc(instance.getId(), step.getId())
            .orElseGet(() -> {
                ApprovalPolicyExecution exec = new ApprovalPolicyExecution();
                exec.setOrganizationId(instance.getOrganizationId());
                exec.setWorkflowInstance(instance);
                exec.setWorkflowStep(step);
                exec.setRoundNumber(1);
                exec.setPolicy(step.getApprovalPolicy() == null ? ApprovalPolicy.ANY_ONE : step.getApprovalPolicy());
                exec.setRequiredCount(1);
                exec.setStatus(PolicyExecutionStatus.PENDING);
                exec.setUpdatedAt(Instant.now());
                return policyExecutionRepository.save(exec);
            });
    }

    private User loadActor(CustomUserDetails principal) {
        return userRepository.findById(NullSafe.uuid(principal.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private ApprovalRecord buildRecord(
        WorkflowTask task,
        User approver,
        ApprovalDecision decision,
        String comments,
        String reason,
        boolean internalOnly,
        Instant now
    ) {
        ApprovalRecord r = new ApprovalRecord();
        r.setOrganizationId(task.getOrganizationId());
        r.setRequest(task.getRequest());
        r.setWorkflowInstance(task.getWorkflowInstance());
        r.setTask(task);
        r.setWorkflowStep(task.getWorkflowStep());
        r.setApprover(approver);
        r.setDecision(decision);
        r.setComments(comments);
        r.setReason(reason);
        r.setInternalOnly(internalOnly);
        r.setDecidedAt(now);
        return r;
    }

    private void saveRevisionSnapshot(
        ServiceRequest sr,
        User submittedBy,
        Map<String, Object> formData,
        String notes
    ) {
        int nextRev = (int) revisionRepository.countByRequestId(sr.getId()) + 1;
        RequestRevision rev = new RequestRevision();
        rev.setOrganizationId(sr.getOrganizationId());
        rev.setRequest(sr);
        rev.setRevisionNumber(nextRev);
        rev.setSubmittedBy(submittedBy);
        rev.setFormDataJson(workflowJsonMapper.writeJson(formData));
        rev.setNotes(notes);
        rev.setCreatedAt(Instant.now());
        revisionRepository.save(rev);
    }

    private Map<String, Object> loadInstanceFormData(UUID instanceId) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (WorkflowInstanceData row : instanceDataRepository.findByInstanceId(instanceId)) {
            map.put(row.getFieldKey(), row.getFieldValue());
        }
        return map;
    }

    private void recordTaskActivity(WorkflowTask task, User actor, String action, String details) {
        TaskActivity act = new TaskActivity();
        act.setTask(task);
        act.setOrganizationId(task.getOrganizationId());
        act.setActor(actor);
        act.setAction(action);
        act.setDetails(details);
        act.setOccurredAt(Instant.now());
        taskActivityRepository.save(act);
    }

    private void recordRequestActivity(ServiceRequest req, User actor, String action, String details) {
        RequestActivity act = new RequestActivity();
        act.setRequest(req);
        act.setOrganizationId(req.getOrganizationId());
        act.setActor(actor);
        act.setAction(action);
        act.setDetails(details);
        act.setOccurredAt(Instant.now());
        requestActivityRepository.save(act);
    }

    private ApprovalRecordDto toRecordDto(ApprovalRecord r) {
        return new ApprovalRecordDto(
            r.getId(),
            r.getRequest() != null ? r.getRequest().getId() : null,
            r.getWorkflowInstance().getId(),
            r.getTask().getId(),
            r.getTask().getTaskNumber(),
            r.getWorkflowStep().getId(),
            r.getWorkflowStep().getName(),
            r.getApprover().getId(),
            r.getApprover().getFullName(),
            r.getDecision(),
            r.getComments(),
            r.getReason(),
            r.isInternalOnly(),
            r.getDelegatedFrom() != null ? r.getDelegatedFrom().getId() : null,
            r.getDelegatedFrom() != null ? r.getDelegatedFrom().getFullName() : null,
            r.getDelegatedTo() != null ? r.getDelegatedTo().getId() : null,
            r.getDelegatedTo() != null ? r.getDelegatedTo().getFullName() : null,
            r.getDecidedAt()
        );
    }

    private void publishApprovalAudit(
        WorkflowTask task,
        User actor,
        CustomUserDetails principal,
        String action,
        String reason
    ) {
        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(task.getOrganizationId())
            .actorUserId(actor != null ? actor.getId() : null)
            .actorName(actor != null ? actor.getFullName() : null)
            .actorRole(principal != null ? principal.getAuthorities().toString() : null)
            .departmentId(task.getAssignedDepartment() != null ? task.getAssignedDepartment().getId() : null)
            .departmentName(task.getAssignedDepartment() != null ? task.getAssignedDepartment().getName() : null)
            .action("APPROVAL_" + action)
            .entityType("TASK")
            .entityId(task.getId().toString())
            .entityDisplay(task.getTaskNumber() + " - " + task.getTitle())
            .outcome(AuditOutcome.SUCCESS)
            .reason(reason)
            .newState(action)
            .build());
    }
}
