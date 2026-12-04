package com.flowforge.workflowengine.service;

import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.response.PageResponse;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.FormFieldType;
import com.flowforge.workflow.StepType;
import com.flowforge.workflow.Workflow;
import com.flowforge.workflow.WorkflowFormDefinitionRepository;
import com.flowforge.workflow.WorkflowFormField;
import com.flowforge.workflow.WorkflowFormFieldRepository;
import com.flowforge.workflow.WorkflowJsonMapper;
import com.flowforge.workflow.WorkflowRepository;
import com.flowforge.workflow.WorkflowStatus;
import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflow.WorkflowStepRepository;
import com.flowforge.workflow.WorkflowVersion;
import com.flowforge.workflow.WorkflowVersionRepository;
import com.flowforge.workflow.WorkflowVersionStatus;
import com.flowforge.workflowengine.ExecutionEventType;
import com.flowforge.workflowengine.InstanceStatus;
import com.flowforge.workflowengine.dto.CancelInstanceRequest;
import com.flowforge.workflowengine.dto.CurrentStepResponse;
import com.flowforge.workflowengine.dto.ExecutionEventResponse;
import com.flowforge.workflowengine.dto.StartWorkflowRequest;
import com.flowforge.workflowengine.dto.WorkflowInstanceResponse;
import com.flowforge.workflowengine.dto.WorkflowInstanceSummary;
import com.flowforge.workflowengine.engine.StepExecutor;
import com.flowforge.workflowengine.entity.WorkflowExecutionEvent;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import com.flowforge.workflowengine.entity.WorkflowInstanceData;
import com.flowforge.workflowengine.event.ApprovalStepReachedEvent;
import com.flowforge.workflowengine.event.WorkflowInstanceCancelledEvent;
import com.flowforge.workflowengine.exception.ConditionEvaluationException;
import com.flowforge.workflowengine.exception.InvalidTransitionException;
import com.flowforge.workflowengine.exception.MaxTransitionsExceededException;
import com.flowforge.workflowengine.exception.WorkflowInstanceConflictException;
import com.flowforge.workflowengine.execution.FormDataValidator;
import com.flowforge.workflowengine.repository.WorkflowExecutionEventRepository;
import com.flowforge.workflowengine.repository.WorkflowInstanceDataRepository;
import com.flowforge.workflowengine.repository.WorkflowInstanceRepository;
import com.flowforge.workflowengine.transition.TransitionResolver;
import com.flowforge.workflowengine.transition.TransitionResolver.WorkflowJsonMapperBridge;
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
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WorkflowExecutionService {

    private static final Map<String, String> ALLOWED_SORT_FIELDS = Map.of(
        "startedAt", "startedAt",
        "updatedAt", "updatedAt",
        "completedAt", "completedAt",
        "status", "status"
    );

    private final WorkflowRepository workflowRepository;
    private final WorkflowVersionRepository workflowVersionRepository;
    private final WorkflowStepRepository workflowStepRepository;
    private final WorkflowFormDefinitionRepository formDefinitionRepository;
    private final WorkflowFormFieldRepository formFieldRepository;
    private final UserRepository userRepository;
    private final WorkflowInstanceRepository instanceRepository;
    private final WorkflowInstanceDataRepository instanceDataRepository;
    private final WorkflowExecutionEventRepository eventRepository;
    private final FormDataValidator formDataValidator;
    private final StepExecutor stepExecutor;
    private final TransitionResolver transitionResolver;
    private final WorkflowJsonMapperBridge jsonMapperBridge;
    private final WorkflowJsonMapper workflowJsonMapper;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(noRollbackFor = {
        MaxTransitionsExceededException.class,
        InvalidTransitionException.class,
        ConditionEvaluationException.class
    })
    public WorkflowInstanceResponse startWorkflow(CustomUserDetails principal, StartWorkflowRequest request) {
        return startWorkflow(principal, request, null);
    }

    @Transactional(noRollbackFor = {
        MaxTransitionsExceededException.class,
        InvalidTransitionException.class,
        ConditionEvaluationException.class
    })
    public WorkflowInstanceResponse startWorkflow(
        CustomUserDetails principal,
        StartWorkflowRequest request,
        Consumer<WorkflowInstance> onInstanceCreated
    ) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        UUID userId = NullSafe.uuid(principal.getId());

        if (request.idempotencyKey() != null
            && instanceRepository.existsByOrganizationIdAndIdempotencyKey(orgId, request.idempotencyKey())) {
            throw new WorkflowInstanceConflictException(
                "A workflow instance with idempotency key '" + request.idempotencyKey() + "' already exists");
        }

        Workflow workflow = workflowRepository.findByIdAndOrganizationIdWithDetails(request.workflowId(), orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Workflow not found"));

        if (workflow.getStatus() != WorkflowStatus.PUBLISHED || workflow.getPublishedVersionNumber() == null) {
            throw new BadRequestException("Only published workflows can be started");
        }

        WorkflowVersion version = workflowVersionRepository
            .findByWorkflowIdAndVersionNumber(workflow.getId(), workflow.getPublishedVersionNumber())
            .orElseThrow(() -> new ResourceNotFoundException("Published workflow version not found"));

        if (version.getStatus() != WorkflowVersionStatus.PUBLISHED) {
            throw new BadRequestException("Referenced workflow version is not published");
        }

        List<WorkflowFormField> formFields = loadFormFields(version.getId());
        formDataValidator.validate(formFields, request.formData());

        User initiator = userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("Initiator user not found"));

        WorkflowInstance instance = new WorkflowInstance();
        instance.setWorkflow(workflow);
        instance.setWorkflowVersion(version);
        instance.setOrganizationId(orgId);
        instance.setInitiatedBy(initiator);
        instance.setStatus(InstanceStatus.RUNNING);
        instance.setIdempotencyKey(request.idempotencyKey());
        instance.setStartedAt(Instant.now());
        try {
            instance = instanceRepository.saveAndFlush(instance);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            if (request.idempotencyKey() != null
                && com.flowforge.common.exception.DataIntegrityViolationClassifier.isWorkflowInstanceIdempotencyConflict(ex)) {
                throw new WorkflowInstanceConflictException(
                    "A workflow instance with idempotency key '" + request.idempotencyKey() + "' already exists");
            }
            throw ex;
        }

        if (onInstanceCreated != null) {
            onInstanceCreated.accept(instance);
        }

        persistFormData(instance, formFields, request.formData());

        recordEvent(instance, ExecutionEventType.WORKFLOW_STARTED, null, initiator,
            "Workflow '" + workflow.getName() + "' (v" + version.getVersionNumber() + ") started");

        List<WorkflowStep> steps = workflowStepRepository.findByWorkflowVersionIdWithAssignees(version.getId());
        WorkflowStep startStep = steps.stream()
            .filter(s -> s.getStepType() == StepType.START)
            .findFirst()
            .orElse(null);
        if (startStep == null) {
            recordEvent(instance, ExecutionEventType.WORKFLOW_FAILED, null, initiator,
                "No START step configured in workflow version");
            instance.setStatus(InstanceStatus.FAILED);
            instanceRepository.save(instance);
            throw new InvalidTransitionException("Workflow version has no START step");
        }

        instance.setCurrentStep(startStep);
        stepExecutor.execute(instance, startStep, version, request.formData(), new int[]{0});
        instance = instanceRepository.save(instance);

        return toResponse(instance, request.formData());
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkflowInstanceSummary> listInstances(
        CustomUserDetails principal,
        InstanceStatus status,
        UUID workflowId,
        UUID initiatedById,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "startedAt", Sort.Direction.DESC
        );
        Page<WorkflowInstance> result = instanceRepository.searchInstances(
            orgId, status, workflowId, initiatedById, pageable
        );
        return PageResponse.from(result.map(this::toSummary));
    }

    @Transactional(readOnly = true)
    public WorkflowInstanceResponse getInstance(CustomUserDetails principal, UUID instanceId) {
        WorkflowInstance instance = loadOrgInstance(principal, instanceId);
        Map<String, Object> formData = loadFormDataMap(instance.getId());
        return toResponse(instance, formData);
    }

    @Transactional(readOnly = true)
    public List<ExecutionEventResponse> getHistory(CustomUserDetails principal, UUID instanceId) {
        WorkflowInstance instance = loadOrgInstance(principal, instanceId);
        return eventRepository.findByInstanceIdOrderByOccurredAtAsc(instance.getId()).stream()
            .map(this::toEventResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public CurrentStepResponse getCurrentStep(CustomUserDetails principal, UUID instanceId) {
        WorkflowInstance instance = loadOrgInstance(principal, instanceId);
        WorkflowStep step = instance.getCurrentStep();
        return new CurrentStepResponse(
            instance.getId(),
            instance.getStatus(),
            step != null ? step.getId() : null,
            step != null ? step.getStepKey() : null,
            step != null ? step.getName() : null,
            step != null ? step.getDescription() : null,
            step != null ? step.getStepType() : null,
            step != null ? step.getAssigneeType() : null,
            step != null ? step.getApprovalPolicy() : null,
            step != null ? step.getApprovalDeadlineHours() : null
        );
    }

    @Transactional
    public WorkflowInstanceResponse cancelWorkflow(
        CustomUserDetails principal,
        UUID instanceId,
        CancelInstanceRequest request
    ) {
        WorkflowInstance instance = loadOrgInstance(principal, instanceId);

        boolean isAdmin = principal.getRoleNames().contains("ADMIN");
        boolean isInitiator = instance.getInitiatedBy().getId().equals(principal.getId());
        if (!isAdmin && !isInitiator) {
            throw new AccessDeniedException("Only the initiator or an administrator can cancel this workflow instance");
        }

        if (instance.getStatus() != InstanceStatus.RUNNING
            && instance.getStatus() != InstanceStatus.WAITING_FOR_APPROVAL) {
            throw new BadRequestException(
                "Only RUNNING or WAITING_FOR_APPROVAL workflow instances can be cancelled (current status: "
                + instance.getStatus() + ")");
        }

        User actor = userRepository.findById(NullSafe.uuid(principal.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        instance.setStatus(InstanceStatus.CANCELLED);
        instance.setCompletedAt(Instant.now());
        instance = instanceRepository.save(instance);

        String reason = request != null && request.reason() != null
            ? "Workflow cancelled: " + request.reason()
            : "Workflow cancelled by " + actor.getFullName();

        recordEvent(instance, ExecutionEventType.WORKFLOW_CANCELLED, instance.getCurrentStep(), actor, reason);
        eventPublisher.publishEvent(new WorkflowInstanceCancelledEvent(instance, actor, reason));

        return toResponse(instance, loadFormDataMap(instance.getId()));
    }

    /**
     * Advances a WAITING_FOR_APPROVAL workflow instance past an approved step.
     */
    @Transactional(noRollbackFor = {
        MaxTransitionsExceededException.class,
        InvalidTransitionException.class,
        ConditionEvaluationException.class
    })
    public WorkflowInstance advanceAfterApproval(UUID instanceId, UUID approvedStepId, User actor, String comments) {
        WorkflowInstance instance = instanceRepository.findById(NullSafe.uuid(instanceId))
            .orElseThrow(() -> new ResourceNotFoundException("Workflow instance not found"));

        if (instance.getStatus() != InstanceStatus.WAITING_FOR_APPROVAL) {
            throw new BadRequestException(
                "Cannot advance workflow instance in status: " + instance.getStatus());
        }
        WorkflowStep currentStep = instance.getCurrentStep();
        if (currentStep == null || !currentStep.getId().equals(approvedStepId)) {
            throw new BadRequestException("Workflow instance is no longer at the approved step");
        }

        recordEvent(instance, ExecutionEventType.APPROVAL_GRANTED, currentStep, actor,
            comments != null ? "Approved by " + actor.getFullName() + ": " + comments
                : "Approved by " + actor.getFullName());

        Map<String, Object> formData = loadFormDataMap(instance.getId());
        WorkflowVersion version = instance.getWorkflowVersion();
        WorkflowStep nextStep = transitionResolver.resolveNext(currentStep, version, formData, jsonMapperBridge);

        recordEvent(instance, ExecutionEventType.TRANSITION_EXECUTED, currentStep, actor,
            "Transition: " + currentStep.getStepKey() + " -> " + nextStep.getStepKey());

        instance.setStatus(InstanceStatus.RUNNING);
        instance.setCurrentStep(nextStep);
        stepExecutor.execute(instance, nextStep, version, formData, new int[]{0});
        return instanceRepository.save(instance);
    }

    /**
     * Marks a WAITING_FOR_APPROVAL workflow instance as REJECTED.
     */
    @Transactional
    public WorkflowInstance rejectWorkflow(UUID instanceId, UUID stepId, User actor, String reason) {
        WorkflowInstance instance = instanceRepository.findById(NullSafe.uuid(instanceId))
            .orElseThrow(() -> new ResourceNotFoundException("Workflow instance not found"));

        if (instance.getStatus() != InstanceStatus.WAITING_FOR_APPROVAL) {
            throw new BadRequestException(
                "Cannot reject workflow instance in status: " + instance.getStatus());
        }

        WorkflowStep step = instance.getCurrentStep();
        instance.setStatus(InstanceStatus.REJECTED);
        instance.setCompletedAt(Instant.now());
        instance = instanceRepository.save(instance);

        recordEvent(instance, ExecutionEventType.APPROVAL_REJECTED, step, actor,
            "Rejected by " + actor.getFullName() + ": " + reason);
        recordEvent(instance, ExecutionEventType.WORKFLOW_REJECTED, step, actor,
            "Workflow rejected at step: " + (step != null ? step.getName() : "Unknown"));
        return instance;
    }

    @Transactional
    public void recordApprovalLifecycleEvent(
        UUID instanceId,
        ExecutionEventType eventType,
        WorkflowStep step,
        User actor,
        String description
    ) {
        WorkflowInstance instance = instanceRepository.findById(NullSafe.uuid(instanceId))
            .orElseThrow(() -> new ResourceNotFoundException("Workflow instance not found"));
        recordEvent(instance, eventType, step, actor, description);
    }

    @Transactional
    public WorkflowInstance resubmitWorkflow(
        UUID instanceId,
        Map<String, Object> updatedFormData,
        User actor,
        String notes,
        boolean retriggerApprovalStep
    ) {
        WorkflowInstance instance = instanceRepository.findById(NullSafe.uuid(instanceId))
            .orElseThrow(() -> new ResourceNotFoundException("Workflow instance not found"));

        if (instance.getStatus() != InstanceStatus.WAITING_FOR_APPROVAL) {
            throw new BadRequestException("Workflow instance cannot be resubmitted in status: " + instance.getStatus());
        }

        WorkflowVersion version = instance.getWorkflowVersion();
        List<WorkflowFormField> formFields = loadFormFields(version.getId());
        formDataValidator.validate(formFields, updatedFormData);

        if (updatedFormData != null && !updatedFormData.isEmpty()) {
            List<WorkflowInstanceData> existingRows = instanceDataRepository.findByInstanceId(instance.getId());
            Map<String, WorkflowInstanceData> byKey = existingRows.stream()
                .collect(Collectors.toMap(r -> r.getFieldKey(), r -> r, (a, b) -> a));
            Map<String, FormFieldType> typeByKey = formFields.stream()
                .collect(Collectors.toMap(f -> f.getFieldKey(), f -> f.getFieldType(), (a, b) -> a));

            for (Map.Entry<String, Object> entry : updatedFormData.entrySet()) {
                WorkflowInstanceData row = byKey.get(entry.getKey());
                if (row == null) {
                    row = new WorkflowInstanceData();
                    row.setInstance(instance);
                    row.setFieldKey(entry.getKey());
                    row.setFieldType(typeByKey.getOrDefault(entry.getKey(), FormFieldType.TEXT));
                }
                row.setFieldValue(entry.getValue() == null ? null : entry.getValue().toString());
                instanceDataRepository.save(row);
            }
        }

        WorkflowStep currentStep = instance.getCurrentStep();
        recordEvent(instance, ExecutionEventType.RESUBMITTED, currentStep, actor,
            notes != null ? "Resubmitted by " + actor.getFullName() + ": " + notes
                : "Resubmitted by " + actor.getFullName());

        if (retriggerApprovalStep && currentStep != null) {
            eventPublisher.publishEvent(new ApprovalStepReachedEvent(instance, currentStep));
        }
        return instance;
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private WorkflowInstance loadOrgInstance(CustomUserDetails principal, UUID instanceId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        return instanceRepository.findByIdAndOrganizationId(instanceId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Workflow instance not found"));
    }

    private List<WorkflowFormField> loadFormFields(UUID versionId) {
        return formDefinitionRepository.findByWorkflowVersionId(versionId)
            .map(def -> formFieldRepository.findByFormDefinitionIdOrderByDisplayOrderAsc(def.getId()))
            .orElse(List.of());
    }

    private void persistFormData(
        WorkflowInstance instance,
        List<WorkflowFormField> fields,
        Map<String, Object> formData
    ) {
        if (formData == null || formData.isEmpty()) {
            return;
        }
        Map<String, FormFieldType> typeByKey = fields.stream()
            .collect(Collectors.toMap(
                f -> f.getFieldKey(),
                f -> f.getFieldType(),
                (a, b) -> a
            ));

        for (Map.Entry<String, Object> entry : formData.entrySet()) {
            WorkflowInstanceData data = new WorkflowInstanceData();
            data.setInstance(instance);
            data.setFieldKey(entry.getKey());
            data.setFieldValue(entry.getValue() == null ? null : entry.getValue().toString());
            data.setFieldType(typeByKey.getOrDefault(entry.getKey(), FormFieldType.TEXT));
            instanceDataRepository.save(data);
        }
    }

    private Map<String, Object> loadFormDataMap(UUID instanceId) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (WorkflowInstanceData row : instanceDataRepository.findByInstanceId(instanceId)) {
            map.put(row.getFieldKey(), row.getFieldValue());
        }
        return map;
    }

    private void recordEvent(
        WorkflowInstance instance,
        ExecutionEventType eventType,
        WorkflowStep step,
        User actor,
        String description
    ) {
        WorkflowExecutionEvent event = new WorkflowExecutionEvent();
        event.setInstance(instance);
        event.setEventType(eventType);
        event.setStep(step);
        event.setActor(actor);
        event.setDescription(description);
        event.setOccurredAt(Instant.now());
        eventRepository.save(event);
    }

    private WorkflowInstanceResponse toResponse(WorkflowInstance instance, Map<String, Object> formData) {
        WorkflowStep step = instance.getCurrentStep();
        return new WorkflowInstanceResponse(
            instance.getId(),
            instance.getWorkflow().getId(),
            instance.getWorkflow().getName(),
            instance.getWorkflow().getCode(),
            instance.getWorkflowVersion().getId(),
            instance.getWorkflowVersion().getVersionNumber(),
            instance.getOrganizationId(),
            instance.getInitiatedBy().getId(),
            instance.getInitiatedBy().getFullName(),
            step != null ? step.getId() : null,
            step != null ? step.getStepKey() : null,
            step != null ? step.getName() : null,
            instance.getStatus(),
            instance.getStartedAt(),
            instance.getCompletedAt(),
            instance.getUpdatedAt(),
            formData
        );
    }

    private WorkflowInstanceSummary toSummary(WorkflowInstance instance) {
        WorkflowStep step = instance.getCurrentStep();
        return new WorkflowInstanceSummary(
            instance.getId(),
            instance.getWorkflow().getId(),
            instance.getWorkflow().getName(),
            instance.getWorkflow().getCode(),
            instance.getWorkflowVersion().getVersionNumber(),
            instance.getInitiatedBy().getId(),
            instance.getInitiatedBy().getFullName(),
            step != null ? step.getStepKey() : null,
            step != null ? step.getName() : null,
            instance.getStatus(),
            instance.getStartedAt(),
            instance.getCompletedAt(),
            instance.getUpdatedAt()
        );
    }

    private ExecutionEventResponse toEventResponse(WorkflowExecutionEvent event) {
        WorkflowStep step = event.getStep();
        User actor = event.getActor();
        return new ExecutionEventResponse(
            event.getId(),
            event.getInstance().getId(),
            event.getEventType(),
            step != null ? step.getId() : null,
            step != null ? step.getStepKey() : null,
            step != null ? step.getName() : null,
            actor != null ? actor.getId() : null,
            actor != null ? actor.getFullName() : null,
            event.getDescription(),
            event.getOccurredAt(),
            workflowJsonMapper.readMap(event.getMetadataJson())
        );
    }
}
