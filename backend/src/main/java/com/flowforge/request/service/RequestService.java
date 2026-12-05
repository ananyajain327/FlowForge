package com.flowforge.request.service;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ConflictException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.response.PageResponse;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import com.flowforge.request.RequestStatus;
import com.flowforge.request.dto.ActivityResponseDto;
import com.flowforge.request.dto.CancelRequestDto;
import com.flowforge.request.dto.CommentRequestDto;
import com.flowforge.request.dto.CommentResponseDto;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.request.dto.RequestDetailResponse;
import com.flowforge.request.dto.RequestStatsResponse;
import com.flowforge.request.dto.RequestSummaryResponse;
import com.flowforge.request.dto.UpdateRequestDto;
import com.flowforge.request.entity.RequestActivity;
import com.flowforge.request.entity.RequestComment;
import com.flowforge.request.entity.ServiceRequest;
import com.flowforge.request.repository.RequestActivityRepository;
import com.flowforge.request.repository.RequestCommentRepository;
import com.flowforge.request.repository.ServiceRequestRepository;
import com.flowforge.security.AuthorizationService;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.task.dto.TaskSummaryResponse;
import com.flowforge.task.entity.WorkflowTask;
import com.flowforge.task.repository.WorkflowTaskRepository;
import com.flowforge.task.service.TaskService;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.Workflow;
import com.flowforge.workflow.WorkflowFormDefinitionRepository;
import com.flowforge.workflow.WorkflowFormField;
import com.flowforge.workflow.WorkflowFormFieldRepository;
import com.flowforge.workflow.WorkflowJsonMapper;
import com.flowforge.workflow.WorkflowRepository;
import com.flowforge.workflow.WorkflowStatus;
import com.flowforge.workflow.WorkflowVersion;
import com.flowforge.workflow.WorkflowVersionRepository;
import com.flowforge.workflowengine.dto.CancelInstanceRequest;
import com.flowforge.workflowengine.dto.ExecutionEventResponse;
import com.flowforge.workflowengine.dto.StartWorkflowRequest;
import com.flowforge.workflowengine.dto.WorkflowInstanceResponse;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import com.flowforge.workflowengine.entity.WorkflowInstanceData;
import com.flowforge.workflowengine.repository.WorkflowInstanceDataRepository;
import com.flowforge.workflowengine.service.WorkflowExecutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RequestService {

    private static final Map<String, String> ALLOWED_SORT_FIELDS = Map.of(
        "createdAt", "createdAt",
        "submittedAt", "submittedAt",
        "updatedAt", "updatedAt",
        "requestNumber", "requestNumber",
        "status", "status"
    );

    private final ServiceRequestRepository requestRepository;
    private final RequestCommentRepository commentRepository;
    private final RequestActivityRepository activityRepository;
    private final WorkflowRepository workflowRepository;
    private final WorkflowVersionRepository workflowVersionRepository;
    private final WorkflowFormDefinitionRepository formDefinitionRepository;
    private final WorkflowFormFieldRepository formFieldRepository;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final WorkflowInstanceDataRepository instanceDataRepository;
    private final SequenceGeneratorService sequenceGenerator;
    private final WorkflowExecutionService workflowExecutionService;
    private final TaskService taskService;
    private final WorkflowJsonMapper workflowJsonMapper;
    private final com.flowforge.workflowengine.execution.FormDataValidator formDataValidator;
    private final ApplicationEventPublisher eventPublisher;
    private final AuthorizationService authorizationService;
    private final WorkflowTaskRepository taskRepository;

    @Transactional
    public RequestDetailResponse createRequest(CustomUserDetails principal, CreateRequestDto dto) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        UUID userId = NullSafe.uuid(principal.getId());

        if (dto.idempotencyKey() != null) {
            requestRepository.findByOrganizationIdAndIdempotencyKey(orgId, dto.idempotencyKey())
                .ifPresent(existing -> { throw new ConflictException(
                    "A request with idempotency key '" + dto.idempotencyKey() + "' already exists"); });
        }

        Workflow workflow = workflowRepository.findByIdAndOrganizationIdWithDetails(dto.workflowId(), orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Workflow not found"));

        if (workflow.getStatus() != WorkflowStatus.PUBLISHED || workflow.getPublishedVersionNumber() == null) {
            throw new BadRequestException("Requests can only be created from published workflows");
        }

        User requester = userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("Requester user not found"));

        Department department = resolveDepartment(dto.departmentId(), requester, orgId);

        ServiceRequest req = new ServiceRequest();
        req.setRequestNumber(sequenceGenerator.nextRequestNumber(orgId));
        req.setOrganizationId(orgId);
        req.setDepartment(department);
        req.setWorkflow(workflow);
        req.setRequester(requester);
        req.setTitle(dto.title());
        req.setDescription(dto.description());
        req.setIdempotencyKey(dto.idempotencyKey());
        req.setDraftFormDataJson(workflowJsonMapper.writeJson(dto.formData()));

        if (dto.saveAsDraft()) {
            req.setStatus(RequestStatus.DRAFT);
            req = requestRepository.save(req);
            recordActivity(req, requester, "DRAFT_CREATED", "Saved request draft " + req.getRequestNumber());
            publishRequestAudit(req, requester, principal, "REQUEST_CREATED", null, "DRAFT", null);
            return getRequestDetail(principal, req.getId());
        }

        req.setStatus(RequestStatus.SUBMITTED);
        req.setSubmittedAt(Instant.now());
        try {
            req = requestRepository.saveAndFlush(req);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            if (dto.idempotencyKey() != null
                && com.flowforge.common.exception.DataIntegrityViolationClassifier.isRequestIdempotencyConflict(ex)) {
                throw new ConflictException("A request with idempotency key '" + dto.idempotencyKey() + "' already exists");
            }
            throw ex;
        }
        recordActivity(req, requester, "REQUEST_SUBMITTED", "Submitted request " + req.getRequestNumber());

        launchWorkflowExecution(principal, req, dto.formData(), dto.idempotencyKey());
        publishRequestSubmittedEvents(req, requester, principal);
        return getRequestDetail(principal, req.getId());
    }

    @Transactional
    public RequestDetailResponse updateDraft(CustomUserDetails principal, UUID requestId, UpdateRequestDto dto) {
        ServiceRequest req = loadAuthorizedRequest(principal, requestId, true);
        if (req.getStatus() != RequestStatus.DRAFT) {
            throw new BadRequestException("Submitted requests cannot be edited");
        }

        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        User actor = userRepository.findById(NullSafe.uuid(principal.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (dto.departmentId() != null) {
            req.setDepartment(resolveDepartment(dto.departmentId(), actor, orgId));
        }
        req.setTitle(dto.title());
        req.setDescription(dto.description());
        req.setDraftFormDataJson(workflowJsonMapper.writeJson(dto.formData()));
        requestRepository.save(req);

        recordActivity(req, actor, "DRAFT_UPDATED", "Updated draft details");
        publishRequestAudit(req, actor, principal, "REQUEST_EDITED", "DRAFT", "DRAFT", null);
        return getRequestDetail(principal, req.getId());
    }

    @Transactional
    public void deleteDraft(CustomUserDetails principal, UUID requestId) {
        ServiceRequest req = loadAuthorizedRequest(principal, requestId, true);
        if (req.getStatus() != RequestStatus.DRAFT) {
            throw new BadRequestException("Only DRAFT requests can be deleted");
        }
        commentRepository.deleteByRequestId(req.getId());
        activityRepository.deleteByRequestId(req.getId());
        requestRepository.delete(req);
        requestRepository.flush();
    }

    @Transactional
    public RequestDetailResponse submitDraft(CustomUserDetails principal, UUID requestId) {
        ServiceRequest req = loadAuthorizedRequest(principal, requestId, true);
        if (req.getStatus() != RequestStatus.DRAFT) {
            throw new BadRequestException("Request has already been submitted");
        }
        if (req.getWorkflow().getStatus() != WorkflowStatus.PUBLISHED
            || req.getWorkflow().getPublishedVersionNumber() == null) {
            throw new BadRequestException("Underlying workflow is no longer published");
        }

        Map<String, Object> formData = workflowJsonMapper.readMap(req.getDraftFormDataJson());
        WorkflowVersion version = workflowVersionRepository
            .findByWorkflowIdAndVersionNumber(req.getWorkflow().getId(), req.getWorkflow().getPublishedVersionNumber())
            .orElseThrow(() -> new ResourceNotFoundException("Published workflow version not found"));

        List<WorkflowFormField> fields = formDefinitionRepository.findByWorkflowVersionId(version.getId())
            .map(def -> formFieldRepository.findByFormDefinitionIdOrderByDisplayOrderAsc(def.getId()))
            .orElse(List.of());
        formDataValidator.validate(fields, formData);

        User actor = userRepository.findById(NullSafe.uuid(principal.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        req.setStatus(RequestStatus.SUBMITTED);
        req.setSubmittedAt(Instant.now());
        req = requestRepository.saveAndFlush(req);
        recordActivity(req, actor, "REQUEST_SUBMITTED", "Submitted draft " + req.getRequestNumber());

        launchWorkflowExecution(principal, req, formData, req.getIdempotencyKey());
        publishRequestSubmittedEvents(req, actor, principal);
        return getRequestDetail(principal, req.getId());
    }

    @Transactional
    public RequestDetailResponse cancelRequest(
        CustomUserDetails principal,
        UUID requestId,
        CancelRequestDto dto
    ) {
        ServiceRequest req = loadAuthorizedRequest(principal, requestId, true);
        if (req.getStatus() == RequestStatus.COMPLETED
            || req.getStatus() == RequestStatus.REJECTED
            || req.getStatus() == RequestStatus.CANCELLED) {
            throw new BadRequestException("Cannot cancel request in status: " + req.getStatus());
        }

        User actor = userRepository.findById(NullSafe.uuid(principal.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (req.getWorkflowInstance() != null) {
            workflowExecutionService.cancelWorkflow(
                principal,
                req.getWorkflowInstance().getId(),
                new CancelInstanceRequest(dto != null ? dto.reason() : null)
            );
        } else {
            req.setStatus(RequestStatus.CANCELLED);
            req.setCompletedAt(Instant.now());
            requestRepository.save(req);
            recordActivity(req, actor, "REQUEST_CANCELLED",
                dto != null && dto.reason() != null ? dto.reason() : "Cancelled by user");
        }

        NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
            .organizationId(req.getOrganizationId())
            .recipientUserId(req.getRequester().getId())
            .recipientEmail(req.getRequester().getEmail())
            .recipientName(req.getRequester().getFullName())
            .type(NotificationType.REQUEST_CANCELLED)
            .priority(NotificationPriority.NORMAL)
            .title("Request cancelled: " + req.getRequestNumber())
            .message("Request \"" + req.getTitle() + "\" (" + req.getRequestNumber() + ") has been cancelled.")
            .relatedRequestId(req.getId())
            .relatedWorkflowId(req.getWorkflow().getId())
            .actionUrl("/pages/request-detail.html?id=" + req.getId())
            .dedupKey("req-cancelled:" + req.getId())
            .build());
        publishRequestAudit(req, actor, principal, "REQUEST_CANCELLED", null, "CANCELLED",
            dto != null ? dto.reason() : null);

        return getRequestDetail(principal, req.getId());
    }

    @Transactional(readOnly = true)
    public PageResponse<RequestSummaryResponse> listRequests(
        CustomUserDetails principal,
        RequestStatus status,
        UUID workflowId,
        UUID departmentId,
        UUID requesterId,
        Instant fromDate,
        Instant toDate,
        String search,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        boolean isAdmin = principal.getRoleNames().contains("ADMIN");
        boolean isManager = principal.getRoleNames().contains("MANAGER");

        UUID effectiveRequesterId = requesterId;
        UUID effectiveDeptId = departmentId;
        if (!isAdmin && !isManager) {
            // Requesters/Approvers see only their own requests here
            effectiveRequesterId = principal.getId();
        } else if (!isAdmin && isManager && requesterId == null && departmentId == null) {
            // Managers without explicit filter see org or department scope
            effectiveDeptId = departmentId;
        }

        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "createdAt", Sort.Direction.DESC
        );
        Page<ServiceRequest> result = requestRepository.searchRequests(
            orgId, status, workflowId, effectiveDeptId, effectiveRequesterId,
            fromDate, toDate, PaginationUtils.normalizeSearch(search), pageable
        );
        return PageResponse.from(result.map(this::toSummary));
    }

    @Transactional(readOnly = true)
    public RequestDetailResponse getRequestDetail(CustomUserDetails principal, UUID requestId) {
        ServiceRequest req = loadAuthorizedRequest(principal, requestId, false);
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());

        Map<String, Object> formData = req.getWorkflowInstance() != null
            ? loadInstanceFormData(req.getWorkflowInstance().getId())
            : workflowJsonMapper.readMap(req.getDraftFormDataJson());

        List<TaskSummaryResponse> tasks = taskService.listTasksForRequest(req.getId(), orgId);
        List<ExecutionEventResponse> executionHistory = req.getWorkflowInstance() != null
            ? workflowExecutionService.getHistory(principal, req.getWorkflowInstance().getId())
            : List.of();
        List<ActivityResponseDto> activity = activityRepository
            .findByRequestIdAndOrgOrderByOccurredAtAsc(req.getId(), orgId)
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
            .findByRequestIdAndOrgOrderByCreatedAtAsc(req.getId(), orgId)
            .stream()
            .map(c -> new CommentResponseDto(
                c.getId(), c.getAuthor().getId(), c.getAuthor().getFullName(),
                c.getBody(), c.getCreatedAt(), c.getUpdatedAt()
            ))
            .toList();

        WorkflowInstance wi = req.getWorkflowInstance();
        return new RequestDetailResponse(
            req.getId(),
            req.getRequestNumber(),
            req.getOrganizationId(),
            req.getDepartment() != null ? req.getDepartment().getId() : null,
            req.getDepartment() != null ? req.getDepartment().getName() : null,
            req.getWorkflow().getId(),
            req.getWorkflow().getName(),
            req.getWorkflow().getCode(),
            req.getWorkflowVersion() != null ? req.getWorkflowVersion().getId() : null,
            req.getWorkflowVersion() != null ? req.getWorkflowVersion().getVersionNumber() : null,
            wi != null ? wi.getId() : null,
            req.getRequester().getId(),
            req.getRequester().getFullName(),
            req.getTitle(),
            req.getDescription(),
            req.getStatus(),
            wi != null && wi.getCurrentStep() != null ? wi.getCurrentStep().getStepKey() : null,
            wi != null && wi.getCurrentStep() != null ? wi.getCurrentStep().getName() : null,
            formData,
            req.getSubmittedAt(),
            req.getCompletedAt(),
            req.getCreatedAt(),
            req.getUpdatedAt(),
            tasks,
            executionHistory,
            activity,
            comments
        );
    }

    @Transactional
    public CommentResponseDto addComment(CustomUserDetails principal, UUID requestId, CommentRequestDto dto) {
        ServiceRequest req = loadAuthorizedRequest(principal, requestId, false);
        User author = userRepository.findById(NullSafe.uuid(principal.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        RequestComment comment = new RequestComment();
        comment.setRequest(req);
        comment.setOrganizationId(req.getOrganizationId());
        comment.setAuthor(author);
        comment.setBody(dto.body());
        comment = commentRepository.save(comment);

        recordActivity(req, author, "COMMENT_ADDED", "Added a comment");
        return new CommentResponseDto(
            comment.getId(), author.getId(), author.getFullName(),
            comment.getBody(), comment.getCreatedAt(), comment.getUpdatedAt()
        );
    }

    @Transactional
    public CommentResponseDto updateComment(
        CustomUserDetails principal,
        UUID requestId,
        UUID commentId,
        CommentRequestDto dto
    ) {
        loadAuthorizedRequest(principal, requestId, false);
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        RequestComment comment = commentRepository.findByIdAndRequestIdAndOrganizationId(commentId, requestId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Comment not found"));
        if (!comment.getAuthor().getId().equals(principal.getId())) {
            throw new AccessDeniedException("You can only edit your own comments");
        }
        comment.setBody(dto.body());
        comment = commentRepository.save(comment);
        return new CommentResponseDto(
            comment.getId(), comment.getAuthor().getId(), comment.getAuthor().getFullName(),
            comment.getBody(), comment.getCreatedAt(), comment.getUpdatedAt()
        );
    }

    @Transactional(readOnly = true)
    public RequestStatsResponse getStats(CustomUserDetails principal, boolean orgWide) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        UUID userId = NullSafe.uuid(principal.getId());
        boolean isPrivileged = principal.getRoleNames().contains("ADMIN") || principal.getRoleNames().contains("MANAGER");

        if (orgWide && isPrivileged) {
            long total = requestRepository.countByOrganizationId(orgId);
            long draft = requestRepository.countByOrganizationIdAndStatus(orgId, RequestStatus.DRAFT);
            long pending = requestRepository.countByOrganizationIdAndStatus(orgId, RequestStatus.WAITING_FOR_APPROVAL)
                + requestRepository.countByOrganizationIdAndStatus(orgId, RequestStatus.SUBMITTED)
                + requestRepository.countByOrganizationIdAndStatus(orgId, RequestStatus.IN_PROGRESS);
            long completed = requestRepository.countByOrganizationIdAndStatus(orgId, RequestStatus.COMPLETED)
                + requestRepository.countByOrganizationIdAndStatus(orgId, RequestStatus.APPROVED);
            long rejected = requestRepository.countByOrganizationIdAndStatus(orgId, RequestStatus.REJECTED);
            long cancelled = requestRepository.countByOrganizationIdAndStatus(orgId, RequestStatus.CANCELLED);

            Map<String, Long> breakdown = new LinkedHashMap<>();
            for (Object[] row : requestRepository.countGroupedByStatus(orgId)) {
                breakdown.put(row[0].toString(), ((Number) row[1]).longValue());
            }
            return new RequestStatsResponse(total, draft, pending, completed, rejected, cancelled, breakdown);
        }

        long total = requestRepository.countByOrganizationIdAndRequesterId(orgId, userId);
        long draft = requestRepository.countByOrganizationIdAndRequesterIdAndStatus(orgId, userId, RequestStatus.DRAFT);
        long pending = requestRepository.countByOrganizationIdAndRequesterIdAndStatus(orgId, userId, RequestStatus.WAITING_FOR_APPROVAL)
            + requestRepository.countByOrganizationIdAndRequesterIdAndStatus(orgId, userId, RequestStatus.SUBMITTED)
            + requestRepository.countByOrganizationIdAndRequesterIdAndStatus(orgId, userId, RequestStatus.IN_PROGRESS);
        long completed = requestRepository.countByOrganizationIdAndRequesterIdAndStatus(orgId, userId, RequestStatus.COMPLETED)
            + requestRepository.countByOrganizationIdAndRequesterIdAndStatus(orgId, userId, RequestStatus.APPROVED);
        long rejected = requestRepository.countByOrganizationIdAndRequesterIdAndStatus(orgId, userId, RequestStatus.REJECTED);
        long cancelled = requestRepository.countByOrganizationIdAndRequesterIdAndStatus(orgId, userId, RequestStatus.CANCELLED);

        return new RequestStatsResponse(total, draft, pending, completed, rejected, cancelled, Map.of());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private void launchWorkflowExecution(
        CustomUserDetails principal,
        ServiceRequest req,
        Map<String, Object> formData,
        String idempotencyKey
    ) {
        StartWorkflowRequest startReq = new StartWorkflowRequest(
            req.getWorkflow().getId(),
            formData,
            idempotencyKey
        );

        WorkflowInstanceResponse instanceRes = workflowExecutionService.startWorkflow(
            principal,
            startReq,
            instance -> {
                req.setWorkflowInstance(instance);
                req.setWorkflowVersion(instance.getWorkflowVersion());
                requestRepository.saveAndFlush(req);
            }
        );

        // Ensure request status stays synchronized even if no listener transitioned it
        ServiceRequest refreshed = requestRepository.findById(NullSafe.uuid(req.getId())).orElse(req);
        if (refreshed.getStatus() == RequestStatus.SUBMITTED) {
            switch (instanceRes.status()) {
                case WAITING_FOR_APPROVAL -> refreshed.setStatus(RequestStatus.WAITING_FOR_APPROVAL);
                case COMPLETED -> {
                    refreshed.setStatus(RequestStatus.COMPLETED);
                    refreshed.setCompletedAt(instanceRes.completedAt());
                }
                case CANCELLED -> {
                    refreshed.setStatus(RequestStatus.CANCELLED);
                    refreshed.setCompletedAt(instanceRes.completedAt());
                }
                case RUNNING -> refreshed.setStatus(RequestStatus.IN_PROGRESS);
                default -> { }
            }
            requestRepository.save(refreshed);
        }
    }

    private ServiceRequest loadAuthorizedRequest(CustomUserDetails principal, UUID requestId, boolean writeAccess) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        ServiceRequest req = requestRepository.findByIdAndOrganizationIdWithDetails(requestId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Request not found"));

        boolean isOwner = authorizationService.isRequestOwner(principal, req);

        if (writeAccess) {
            if (!isOwner && !authorizationService.isAdmin(principal)) {
                throw new AccessDeniedException("Only the requester or an administrator can modify this request");
            }
            return req;
        }

        if (authorizationService.isPrivileged(principal) || isOwner) {
            return req;
        }
        // Approvers may view only when they have a real assignment/eligibility on a task for this request.
        List<WorkflowTask> requestTasks = taskRepository.findByRequestIdAndOrganizationIdOrderByCreatedAtAsc(req.getId(), orgId);
        if (authorizationService.canViewRequest(principal, req, requestTasks)) {
            return req;
        }
        throw new AccessDeniedException("You do not have permission to view this request");
    }

    private Department resolveDepartment(UUID requestedDeptId, User requester, UUID orgId) {
        if (requestedDeptId != null) {
            return departmentRepository.findByIdAndOrganizationId(requestedDeptId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found in your organization"));
        }
        return requester.getDepartment();
    }

    private Map<String, Object> loadInstanceFormData(UUID instanceId) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (WorkflowInstanceData row : instanceDataRepository.findByInstanceId(instanceId)) {
            map.put(row.getFieldKey(), row.getFieldValue());
        }
        return map;
    }

    private void recordActivity(ServiceRequest request, User actor, String action, String details) {
        RequestActivity act = new RequestActivity();
        act.setRequest(request);
        act.setOrganizationId(request.getOrganizationId());
        act.setActor(actor);
        act.setAction(action);
        act.setDetails(details);
        act.setOccurredAt(Instant.now());
        activityRepository.save(act);
    }

    private RequestSummaryResponse toSummary(ServiceRequest r) {
        WorkflowInstance wi = r.getWorkflowInstance();
        String currentStepName = wi != null && wi.getCurrentStep() != null ? wi.getCurrentStep().getName() : null;
        return new RequestSummaryResponse(
            r.getId(),
            r.getRequestNumber(),
            r.getWorkflow().getId(),
            r.getWorkflow().getName(),
            r.getWorkflow().getCode(),
            r.getTitle(),
            r.getStatus(),
            currentStepName,
            r.getRequester().getId(),
            r.getRequester().getFullName(),
            r.getDepartment() != null ? r.getDepartment().getId() : null,
            r.getDepartment() != null ? r.getDepartment().getName() : null,
            r.getSubmittedAt(),
            r.getCreatedAt(),
            r.getUpdatedAt()
        );
    }

    private void publishRequestSubmittedEvents(ServiceRequest req, User actor, CustomUserDetails principal) {
        NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
            .organizationId(req.getOrganizationId())
            .recipientUserId(req.getRequester().getId())
            .recipientEmail(req.getRequester().getEmail())
            .recipientName(req.getRequester().getFullName())
            .type(NotificationType.REQUEST_SUBMITTED)
            .priority(NotificationPriority.NORMAL)
            .title("Request submitted: " + req.getRequestNumber())
            .message("Your request \"" + req.getTitle() + "\" (" + req.getRequestNumber() + ") has been submitted.")
            .relatedRequestId(req.getId())
            .relatedWorkflowId(req.getWorkflow().getId())
            .actionUrl("/pages/request-detail.html?id=" + req.getId())
            .emailTemplate("REQUEST_STATUS_UPDATE")
            .emailSubject("[FlowForge] Request Submitted: " + req.getRequestNumber())
            .dedupKey("req-submitted:" + req.getId())
            .sendEmail(true)
            .build());

        publishRequestAudit(req, actor, principal, "REQUEST_SUBMITTED", "DRAFT", "SUBMITTED", null);
    }

    private void publishRequestAudit(
        ServiceRequest req,
        User actor,
        CustomUserDetails principal,
        String action,
        String previousState,
        String newState,
        String reason
    ) {
        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(req.getOrganizationId())
            .actorUserId(actor != null ? actor.getId() : null)
            .actorName(actor != null ? actor.getFullName() : null)
            .actorRole(principal != null ? principal.getAuthorities().toString() : null)
            .departmentId(req.getDepartment() != null ? req.getDepartment().getId() : null)
            .departmentName(req.getDepartment() != null ? req.getDepartment().getName() : null)
            .action(action)
            .entityType("REQUEST")
            .entityId(req.getId().toString())
            .entityDisplay(req.getRequestNumber() + " - " + req.getTitle())
            .outcome(AuditOutcome.SUCCESS)
            .reason(reason)
            .previousState(previousState)
            .newState(newState)
            .build());
    }
}
