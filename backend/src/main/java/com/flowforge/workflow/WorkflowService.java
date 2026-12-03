package com.flowforge.workflow;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ConflictException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.response.PageResponse;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.common.util.SlugUtils;
import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.dto.ConditionGroupDto;
import com.flowforge.workflow.dto.FormDefinitionDto;
import com.flowforge.workflow.dto.FormFieldDto;
import com.flowforge.workflow.dto.SlaConfigDto;
import com.flowforge.workflow.dto.UpdateWorkflowStatusRequest;
import com.flowforge.workflow.dto.WorkflowDashboardResponse;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowResponse;
import com.flowforge.workflow.dto.WorkflowStepDto;
import com.flowforge.workflow.dto.WorkflowSummaryResponse;
import com.flowforge.workflow.dto.WorkflowTransitionDto;
import com.flowforge.workflow.dto.WorkflowValidationResponse;
import com.flowforge.workflow.dto.WorkflowVersionCompareResponse;
import com.flowforge.workflow.dto.WorkflowVersionResponse;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowService {

    private static final Map<String, String> ALLOWED_SORT_FIELDS = Map.of(
        "name", "name",
        "code", "code",
        "category", "category",
        "status", "status",
        "createdAt", "createdAt",
        "updatedAt", "updatedAt"
    );

    private final WorkflowRepository workflowRepository;
    private final WorkflowVersionRepository versionRepository;
    private final WorkflowStepRepository stepRepository;
    private final WorkflowTransitionRepository transitionRepository;
    private final WorkflowFormDefinitionRepository formDefinitionRepository;
    private final WorkflowFormFieldRepository formFieldRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final WorkflowValidationService validationService;
    private final WorkflowJsonMapper jsonMapper;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public WorkflowResponse createWorkflow(CustomUserDetails principal, WorkflowRequest request) {
        UUID organizationId = principal.getOrganizationId();
        Organization org = organizationRepository.findById(NullSafe.uuid(organizationId))
            .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        User actor = findActor(organizationId, principal.getId());

        String resolvedCode = resolveUniqueCode(organizationId, request.code(), request.name());

        Workflow workflow = new Workflow();
        workflow.setOrganization(org);
        workflow.setName(request.name());
        workflow.setCode(resolvedCode);
        workflow.setDescription(request.description());
        workflow.setCategory(request.category());
        workflow.setStatus(WorkflowStatus.DRAFT);
        workflow.setCurrentVersionNumber(1);
        workflow.setPublishedVersionNumber(null);
        workflow.setCreatedBy(actor);
        workflow.setUpdatedBy(actor);
        Workflow savedWorkflow = workflowRepository.save(workflow);

        WorkflowVersion version = new WorkflowVersion();
        version.setWorkflow(savedWorkflow);
        version.setVersionNumber(1);
        version.setStatus(WorkflowVersionStatus.DRAFT);
        version.setCreatedBy(actor);
        version.setSlaConfigJson(jsonMapper.writeJson(
            request.slaConfig() != null ? request.slaConfig() : new SlaConfigDto(48, 12, true)
        ));
        WorkflowVersion savedVersion = versionRepository.save(version);

        List<WorkflowStepDto> initialSteps = request.steps() != null
            ? request.steps()
            : defaultInitialSteps();
        List<WorkflowTransitionDto> initialTransitions = request.transitions() != null
            ? request.transitions()
            : (request.steps() == null ? defaultInitialTransitions() : List.of());

        persistVersionDefinition(
            organizationId,
            savedVersion,
            request.form(),
            initialSteps,
            initialTransitions
        );

        log.info("Created workflow id={} code={} orgId={} by={}",
            savedWorkflow.getId(), savedWorkflow.getCode(), organizationId, actor.getId());

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(organizationId)
            .actorUserId(actor.getId())
            .actorName(actor.getFullName())
            .actorRole(principal.getAuthorities().toString())
            .action("WORKFLOW_CREATED")
            .entityType("WORKFLOW")
            .entityId(savedWorkflow.getId().toString())
            .entityDisplay(savedWorkflow.getName() + " (" + savedWorkflow.getCode() + ")")
            .outcome(AuditOutcome.SUCCESS)
            .newState("status=DRAFT,version=1")
            .build());

        return buildWorkflowResponse(savedWorkflow, savedVersion);
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkflowSummaryResponse> listWorkflows(
        CustomUserDetails principal,
        String search,
        String category,
        WorkflowStatus status,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        UUID organizationId = principal.getOrganizationId();
        boolean privileged = isAdminOrManager(principal);
        boolean onlyPublished = !privileged;
        if (onlyPublished && status != null && status != WorkflowStatus.PUBLISHED) {
            Pageable emptyPageable = PaginationUtils.buildPageable(
                page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "updatedAt", Sort.Direction.DESC
            );
            return PageResponse.from(Page.empty(NullSafe.pageable(emptyPageable)));
        }

        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "updatedAt", Sort.Direction.DESC
        );
        String normalizedSearch = PaginationUtils.normalizeSearch(search);
        String normalizedCategory = PaginationUtils.normalizeSearch(category);

        Page<Workflow> wfPage = workflowRepository.searchWorkflows(
            organizationId,
            status,
            onlyPublished,
            normalizedCategory,
            normalizedSearch,
            pageable
        );

        return PageResponse.from(wfPage.map(w -> toSummary(w, !privileged)));
    }

    @Transactional(readOnly = true)
    public WorkflowDashboardResponse getDashboard(UUID organizationId) {
        long total = workflowRepository.countByOrganizationId(organizationId);
        long published = workflowRepository.countByOrganizationIdAndStatus(organizationId, WorkflowStatus.PUBLISHED);
        long draft = workflowRepository.countByOrganizationIdAndStatus(organizationId, WorkflowStatus.DRAFT);
        long archived = workflowRepository.countByOrganizationIdAndStatus(organizationId, WorkflowStatus.ARCHIVED);

        List<String> categories = workflowRepository.findDistinctCategoriesByOrganizationId(organizationId);
        List<WorkflowSummaryResponse> recent = workflowRepository
            .findTopRecentlyUpdatedByOrganizationId(organizationId, PageRequest.of(0, 5))
            .stream()
            .map(w -> toSummary(w, false))
            .toList();

        return new WorkflowDashboardResponse(total, published, draft, archived, categories, recent);
    }

    @Transactional(readOnly = true)
    public WorkflowResponse getWorkflow(CustomUserDetails principal, UUID workflowId) {
        Workflow workflow = findWorkflowInOrg(principal.getOrganizationId(), workflowId);
        boolean privileged = isAdminOrManager(principal);
        if (!privileged && workflow.getStatus() != WorkflowStatus.PUBLISHED) {
            throw new AccessDeniedException("You do not have permission to view draft or archived workflows");
        }

        WorkflowVersion targetVersion;
        if (!privileged && workflow.getPublishedVersionNumber() != null) {
            targetVersion = versionRepository
                .findByWorkflowIdAndVersionNumber(workflow.getId(), workflow.getPublishedVersionNumber())
                .orElseThrow(() -> new ResourceNotFoundException("Published workflow version not found"));
        } else {
            targetVersion = versionRepository
                .findByWorkflowIdAndVersionNumber(workflow.getId(), workflow.getCurrentVersionNumber())
                .orElseThrow(() -> new ResourceNotFoundException("Workflow version not found"));
        }

        return buildWorkflowResponse(workflow, targetVersion);
    }

    @Transactional
    public WorkflowResponse updateWorkflow(
        CustomUserDetails principal,
        UUID workflowId,
        WorkflowRequest request
    ) {
        UUID organizationId = principal.getOrganizationId();
        Workflow workflow = findWorkflowInOrg(organizationId, workflowId);
        if (workflow.getStatus() == WorkflowStatus.ARCHIVED) {
            throw new BadRequestException("Archived workflows cannot be edited. Restore or duplicate it first.");
        }

        if (request.code() != null && !request.code().equalsIgnoreCase(workflow.getCode())) {
            if (workflowRepository.existsByOrganizationIdAndCodeIgnoreCaseAndIdNot(
                organizationId, request.code(), workflowId
            )) {
                throw new ConflictException("A workflow with code '" + request.code() + "' already exists");
            }
            workflow.setCode(request.code());
        }

        User actor = findActor(organizationId, principal.getId());
        workflow.setName(request.name());
        workflow.setDescription(request.description());
        workflow.setCategory(request.category());
        workflow.setUpdatedBy(actor);

        WorkflowVersion currentVersion = versionRepository
            .findByWorkflowIdAndVersionNumber(workflow.getId(), workflow.getCurrentVersionNumber())
            .orElseThrow(() -> new ResourceNotFoundException("Current workflow version not found"));

        WorkflowVersion editableDraft;
        if (currentVersion.getStatus() == WorkflowVersionStatus.DRAFT) {
            editableDraft = currentVersion;
            clearVersionDefinition(editableDraft.getId());
        } else {
            // Preserve published versions immutably by creating a new DRAFT version.
            int nextVersionNum = workflow.getCurrentVersionNumber() + 1;
            workflow.setCurrentVersionNumber(nextVersionNum);

            WorkflowVersion newDraft = new WorkflowVersion();
            newDraft.setWorkflow(workflow);
            newDraft.setVersionNumber(nextVersionNum);
            newDraft.setStatus(WorkflowVersionStatus.DRAFT);
            newDraft.setCreatedBy(actor);
            editableDraft = versionRepository.save(newDraft);
        }

        editableDraft.setSlaConfigJson(jsonMapper.writeJson(request.slaConfig()));
        WorkflowVersion savedVersion = versionRepository.save(editableDraft);
        Workflow savedWorkflow = workflowRepository.save(workflow);

        persistVersionDefinition(
            organizationId,
            savedVersion,
            request.form(),
            request.steps() != null ? request.steps() : List.of(),
            request.transitions() != null ? request.transitions() : List.of()
        );

        log.info("Updated workflow id={} version={} status={} orgId={}",
            savedWorkflow.getId(), savedVersion.getVersionNumber(), savedVersion.getStatus(), organizationId);

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(organizationId)
            .actorUserId(principal.getId())
            .actorName(principal.getUsername())
            .actorRole(principal.getAuthorities().toString())
            .action("WORKFLOW_MODIFIED")
            .entityType("WORKFLOW")
            .entityId(savedWorkflow.getId().toString())
            .entityDisplay(savedWorkflow.getName())
            .outcome(AuditOutcome.SUCCESS)
            .newState("version=" + savedVersion.getVersionNumber())
            .build());

        return buildWorkflowResponse(savedWorkflow, savedVersion);
    }

    @Transactional
    public void deleteWorkflow(CustomUserDetails principal, UUID workflowId) {
        UUID organizationId = principal.getOrganizationId();
        Workflow workflow = findWorkflowInOrg(organizationId, workflowId);
        if (workflow.getPublishedVersionNumber() != null) {
            // Preserve immutable published history by archiving instead of hard-deleting
            workflow.setStatus(WorkflowStatus.ARCHIVED);
            workflow.setUpdatedBy(findActor(organizationId, principal.getId()));
            workflowRepository.save(workflow);
            NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
                .organizationId(organizationId)
                .actorUserId(principal.getId())
                .actorName(principal.getUsername())
                .actorRole(principal.getAuthorities().toString())
                .action("WORKFLOW_ARCHIVED")
                .entityType("WORKFLOW")
                .entityId(workflow.getId().toString())
                .entityDisplay(workflow.getName())
                .outcome(AuditOutcome.SUCCESS)
                .newState("status=ARCHIVED")
                .build());
            log.info("Archived previously published workflow id={} via delete request orgId={}", workflowId, organizationId);
            return;
        }
        workflowRepository.delete(workflow);
        log.info("Deleted draft workflow id={} orgId={}", workflowId, organizationId);
    }

    @Transactional
    public WorkflowResponse updateStatus(
        CustomUserDetails principal,
        UUID workflowId,
        UpdateWorkflowStatusRequest request
    ) {
        UUID organizationId = principal.getOrganizationId();
        Workflow workflow = findWorkflowInOrg(organizationId, workflowId);
        User actor = findActor(organizationId, principal.getId());

        if (request.status() == WorkflowStatus.PUBLISHED && workflow.getPublishedVersionNumber() == null) {
            throw new BadRequestException("Use the publish endpoint to validate and publish a draft workflow.");
        }

        workflow.setStatus(request.status());
        workflow.setUpdatedBy(actor);
        Workflow saved = workflowRepository.save(workflow);

        WorkflowVersion currentVersion = versionRepository
            .findByWorkflowIdAndVersionNumber(saved.getId(), saved.getCurrentVersionNumber())
            .orElseThrow(() -> new ResourceNotFoundException("Workflow version not found"));

        return buildWorkflowResponse(saved, currentVersion);
    }

    @Transactional(readOnly = true)
    public WorkflowValidationResponse validateWorkflow(UUID organizationId, UUID workflowId) {
        Workflow workflow = findWorkflowInOrg(organizationId, workflowId);
        WorkflowVersion currentVersion = versionRepository
            .findByWorkflowIdAndVersionNumber(workflow.getId(), workflow.getCurrentVersionNumber())
            .orElseThrow(() -> new ResourceNotFoundException("Workflow version not found"));

        WorkflowVersionResponse versionDto = buildVersionResponse(currentVersion);
        return validationService.validate(
            organizationId,
            workflow.getName(),
            versionDto.slaConfig(),
            versionDto.form(),
            versionDto.steps(),
            versionDto.transitions()
        );
    }

    @Transactional
    public WorkflowResponse publishWorkflow(CustomUserDetails principal, UUID workflowId) {
        UUID organizationId = principal.getOrganizationId();
        Workflow workflow = findWorkflowInOrg(organizationId, workflowId);
        if (workflow.getStatus() == WorkflowStatus.ARCHIVED) {
            throw new BadRequestException("Archived workflows cannot be published. Restore to draft first.");
        }

        WorkflowVersion draftVersion = versionRepository
            .findByWorkflowIdAndVersionNumber(workflow.getId(), workflow.getCurrentVersionNumber())
            .orElseThrow(() -> new ResourceNotFoundException("Current workflow version not found"));

        if (draftVersion.getStatus() == WorkflowVersionStatus.PUBLISHED) {
            throw new BadRequestException("Version " + draftVersion.getVersionNumber() + " is already published.");
        }

        WorkflowVersionResponse versionDto = buildVersionResponse(draftVersion);
        WorkflowValidationResponse validation = validationService.validate(
            organizationId,
            workflow.getName(),
            versionDto.slaConfig(),
            versionDto.form(),
            versionDto.steps(),
            versionDto.transitions()
        );

        if (!validation.valid()) {
            throw new WorkflowValidationException(
                "Workflow validation failed with " + validation.errors().size() + " error(s).",
                validation
            );
        }

        // Supersede previous PUBLISHED versions while preserving their snapshots
        List<WorkflowVersion> previousPublished = versionRepository.findByWorkflowIdAndStatus(
            workflow.getId(), WorkflowVersionStatus.PUBLISHED
        );
        for (WorkflowVersion prev : previousPublished) {
            prev.setStatus(WorkflowVersionStatus.ARCHIVED);
            versionRepository.save(prev);
        }

        User publisher = findActor(organizationId, principal.getId());
        draftVersion.setStatus(WorkflowVersionStatus.PUBLISHED);
        draftVersion.setPublishedBy(publisher);
        draftVersion.setPublishedAt(Instant.now());
        WorkflowVersion savedPublished = versionRepository.save(draftVersion);

        workflow.setStatus(WorkflowStatus.PUBLISHED);
        workflow.setPublishedVersionNumber(savedPublished.getVersionNumber());
        workflow.setUpdatedBy(publisher);
        Workflow savedWorkflow = workflowRepository.save(workflow);

        NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
            .organizationId(organizationId)
            .recipientUserId(publisher.getId())
            .recipientEmail(publisher.getEmail())
            .recipientName(publisher.getFullName())
            .type(NotificationType.WORKFLOW_PUBLISHED)
            .priority(NotificationPriority.NORMAL)
            .title("Workflow published: " + savedWorkflow.getName())
            .message("Version " + savedPublished.getVersionNumber() + " of " + savedWorkflow.getName() + " is now published and ready for requests.")
            .relatedWorkflowId(savedWorkflow.getId())
            .actionUrl("/pages/workflows.html")
            .dedupKey("wf-pub:" + savedWorkflow.getId() + ":v" + savedPublished.getVersionNumber())
            .build());

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(organizationId)
            .actorUserId(publisher.getId())
            .actorName(publisher.getFullName())
            .actorRole(principal.getAuthorities().toString())
            .action("WORKFLOW_PUBLISHED")
            .entityType("WORKFLOW")
            .entityId(savedWorkflow.getId().toString())
            .entityDisplay(savedWorkflow.getName())
            .outcome(AuditOutcome.SUCCESS)
            .newState("status=PUBLISHED,version=" + savedPublished.getVersionNumber())
            .build());

        log.info("Published workflow id={} version={} by={} orgId={}",
            savedWorkflow.getId(), savedPublished.getVersionNumber(), publisher.getId(), organizationId);

        return buildWorkflowResponse(savedWorkflow, savedPublished);
    }

    @Transactional
    public WorkflowResponse duplicateWorkflow(CustomUserDetails principal, UUID workflowId) {
        UUID organizationId = principal.getOrganizationId();
        Workflow source = findWorkflowInOrg(organizationId, workflowId);
        WorkflowVersion sourceVersion = versionRepository
            .findByWorkflowIdAndVersionNumber(source.getId(), source.getCurrentVersionNumber())
            .orElseThrow(() -> new ResourceNotFoundException("Workflow version not found"));
        WorkflowVersionResponse snapshot = buildVersionResponse(sourceVersion);

        String copyName = source.getName() + " (Copy)";
        if (copyName.length() > 150) {
            copyName = copyName.substring(0, 150);
        }

        WorkflowRequest duplicateRequest = new WorkflowRequest(
            copyName,
            null,
            source.getDescription(),
            source.getCategory(),
            snapshot.slaConfig(),
            snapshot.form(),
            snapshot.steps(),
            snapshot.transitions()
        );

        return createWorkflow(principal, duplicateRequest);
    }

    @Transactional(readOnly = true)
    public List<WorkflowVersionResponse> listVersions(CustomUserDetails principal, UUID workflowId) {
        Workflow workflow = findWorkflowInOrg(principal.getOrganizationId(), workflowId);
        boolean privileged = isAdminOrManager(principal);
        if (!privileged && workflow.getStatus() != WorkflowStatus.PUBLISHED) {
            throw new AccessDeniedException("You do not have permission to view draft workflow versions");
        }

        return versionRepository.findByWorkflowIdOrderByVersionNumberDesc(workflow.getId())
            .stream()
            .filter(v -> privileged || v.getStatus() == WorkflowVersionStatus.PUBLISHED)
            .map(this::buildVersionResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public WorkflowVersionCompareResponse compareVersions(
        CustomUserDetails principal,
        UUID workflowId,
        int fromVersionNumber,
        int toVersionNumber
    ) {
        Workflow workflow = findWorkflowInOrg(principal.getOrganizationId(), workflowId);
        boolean privileged = isAdminOrManager(principal);

        WorkflowVersion fromEntity = versionRepository
            .findByWorkflowIdAndVersionNumber(workflow.getId(), fromVersionNumber)
            .orElseThrow(() -> new ResourceNotFoundException("Source workflow version v" + fromVersionNumber + " not found"));
        WorkflowVersion toEntity = versionRepository
            .findByWorkflowIdAndVersionNumber(workflow.getId(), toVersionNumber)
            .orElseThrow(() -> new ResourceNotFoundException("Target workflow version v" + toVersionNumber + " not found"));

        if (!privileged && (fromEntity.getStatus() == WorkflowVersionStatus.DRAFT || toEntity.getStatus() == WorkflowVersionStatus.DRAFT)) {
            throw new AccessDeniedException("You do not have permission to compare draft workflow versions");
        }

        WorkflowVersionResponse from = buildVersionResponse(fromEntity);
        WorkflowVersionResponse to = buildVersionResponse(toEntity);

        Map<String, WorkflowStepDto> fromSteps = new LinkedHashMap<>();
        (from.steps() != null ? from.steps() : List.<WorkflowStepDto>of())
            .forEach(s -> fromSteps.put(s.stepKey(), s));
        Map<String, WorkflowStepDto> toSteps = new LinkedHashMap<>();
        (to.steps() != null ? to.steps() : List.<WorkflowStepDto>of())
            .forEach(s -> toSteps.put(s.stepKey(), s));

        List<String> stepsAdded = new ArrayList<>();
        List<String> stepsRemoved = new ArrayList<>();
        List<String> stepsModified = new ArrayList<>();

        toSteps.forEach((key, s) -> {
            WorkflowStepDto prev = fromSteps.get(key);
            if (prev == null) {
                stepsAdded.add(s.name() + " (" + s.stepKey() + ", " + s.stepType() + ")");
            } else {
                List<String> diffs = new ArrayList<>();
                if (!Objects.equals(prev.name(), s.name())) diffs.add("name: '" + prev.name() + "' -> '" + s.name() + "'");
                if (!Objects.equals(prev.stepType(), s.stepType())) diffs.add("type: " + prev.stepType() + " -> " + s.stepType());
                if (!Objects.equals(prev.approvalPolicy(), s.approvalPolicy())) diffs.add("policy: " + prev.approvalPolicy() + " -> " + s.approvalPolicy());
                if (!Objects.equals(prev.assigneeType(), s.assigneeType()) || !Objects.equals(prev.assigneeRole(), s.assigneeRole())) {
                    diffs.add("assignee: " + prev.assigneeType() + "/" + prev.assigneeRole() + " -> " + s.assigneeType() + "/" + s.assigneeRole());
                }
                if (!Objects.equals(prev.approvalDeadlineHours(), s.approvalDeadlineHours())) {
                    diffs.add("deadlineHours: " + prev.approvalDeadlineHours() + " -> " + s.approvalDeadlineHours());
                }
                if (!diffs.isEmpty()) {
                    stepsModified.add(s.name() + " (" + s.stepKey() + "): " + String.join(", ", diffs));
                }
            }
        });
        fromSteps.forEach((key, prev) -> {
            if (!toSteps.containsKey(key)) {
                stepsRemoved.add(prev.name() + " (" + prev.stepKey() + ", " + prev.stepType() + ")");
            }
        });

        Set<String> fromTransitions = new LinkedHashSet<>();
        (from.transitions() != null ? from.transitions() : List.<WorkflowTransitionDto>of())
            .forEach(t -> fromTransitions.add(t.fromStepKey() + " -> " + t.toStepKey() + " [" + t.routeType() + "]"));
        Set<String> toTransitions = new LinkedHashSet<>();
        (to.transitions() != null ? to.transitions() : List.<WorkflowTransitionDto>of())
            .forEach(t -> toTransitions.add(t.fromStepKey() + " -> " + t.toStepKey() + " [" + t.routeType() + "]"));

        List<String> transitionsAdded = toTransitions.stream().filter(t -> !fromTransitions.contains(t)).toList();
        List<String> transitionsRemoved = fromTransitions.stream().filter(t -> !toTransitions.contains(t)).toList();

        Map<String, FormFieldDto> fromFields = new LinkedHashMap<>();
        if (from.form() != null && from.form().fields() != null) {
            from.form().fields().forEach(f -> fromFields.put(f.fieldKey(), f));
        }
        Map<String, FormFieldDto> toFields = new LinkedHashMap<>();
        if (to.form() != null && to.form().fields() != null) {
            to.form().fields().forEach(f -> toFields.put(f.fieldKey(), f));
        }

        List<String> fieldsAdded = new ArrayList<>();
        List<String> fieldsRemoved = new ArrayList<>();
        List<String> fieldsModified = new ArrayList<>();

        toFields.forEach((key, f) -> {
            FormFieldDto prev = fromFields.get(key);
            if (prev == null) {
                fieldsAdded.add(f.label() + " (" + f.fieldKey() + ", " + f.fieldType() + ")");
            } else {
                List<String> diffs = new ArrayList<>();
                if (!Objects.equals(prev.label(), f.label())) diffs.add("label");
                if (!Objects.equals(prev.fieldType(), f.fieldType())) diffs.add("type: " + prev.fieldType() + " -> " + f.fieldType());
                if (prev.required() != f.required()) diffs.add("required: " + prev.required() + " -> " + f.required());
                if (!diffs.isEmpty()) {
                    fieldsModified.add(f.label() + " (" + f.fieldKey() + "): " + String.join(", ", diffs));
                }
            }
        });
        fromFields.forEach((key, prev) -> {
            if (!toFields.containsKey(key)) {
                fieldsRemoved.add(prev.label() + " (" + prev.fieldKey() + ", " + prev.fieldType() + ")");
            }
        });

        List<String> slaChanges = new ArrayList<>();
        SlaConfigDto slaFrom = from.slaConfig();
        SlaConfigDto slaTo = to.slaConfig();
        if (!Objects.equals(slaFrom != null ? slaFrom.defaultTargetHours() : null, slaTo != null ? slaTo.defaultTargetHours() : null)) {
            slaChanges.add("Default SLA Target Hours: "
                + (slaFrom != null ? slaFrom.defaultTargetHours() : null) + " -> "
                + (slaTo != null ? slaTo.defaultTargetHours() : null));
        }
        if (!Objects.equals(slaFrom != null ? slaFrom.reminderBeforeHours() : null, slaTo != null ? slaTo.reminderBeforeHours() : null)) {
            slaChanges.add("Reminder Before Hours: "
                + (slaFrom != null ? slaFrom.reminderBeforeHours() : null) + " -> "
                + (slaTo != null ? slaTo.reminderBeforeHours() : null));
        }
        if (!Objects.equals(slaFrom != null ? slaFrom.escalationEnabled() : null, slaTo != null ? slaTo.escalationEnabled() : null)) {
            slaChanges.add("Escalation Enabled: "
                + (slaFrom != null ? slaFrom.escalationEnabled() : null) + " -> "
                + (slaTo != null ? slaTo.escalationEnabled() : null));
        }

        int totalDiffs = stepsAdded.size() + stepsRemoved.size() + stepsModified.size()
            + transitionsAdded.size() + transitionsRemoved.size()
            + fieldsAdded.size() + fieldsRemoved.size() + fieldsModified.size()
            + slaChanges.size();
        String summary = totalDiffs == 0
            ? "No structural differences between v" + fromVersionNumber + " and v" + toVersionNumber + "."
            : String.format(
                "v%d -> v%d: %d step change(s), %d transition change(s), %d form field change(s), %d SLA change(s).",
                fromVersionNumber, toVersionNumber,
                stepsAdded.size() + stepsRemoved.size() + stepsModified.size(),
                transitionsAdded.size() + transitionsRemoved.size(),
                fieldsAdded.size() + fieldsRemoved.size() + fieldsModified.size(),
                slaChanges.size()
            );

        return new WorkflowVersionCompareResponse(
            workflow.getId(),
            workflow.getName(),
            fromVersionNumber,
            toVersionNumber,
            summary,
            List.copyOf(stepsAdded),
            List.copyOf(stepsRemoved),
            List.copyOf(stepsModified),
            List.copyOf(transitionsAdded),
            List.copyOf(transitionsRemoved),
            List.copyOf(fieldsAdded),
            List.copyOf(fieldsRemoved),
            List.copyOf(fieldsModified),
            List.copyOf(slaChanges)
        );
    }

    @Transactional
    public WorkflowResponse rollbackToVersion(
        CustomUserDetails principal,
        UUID workflowId,
        int targetVersionNumber
    ) {
        UUID organizationId = principal.getOrganizationId();
        Workflow workflow = findWorkflowInOrg(organizationId, workflowId);
        if (workflow.getStatus() == WorkflowStatus.ARCHIVED) {
            throw new BadRequestException("Archived workflows cannot be rolled back. Restore to draft first.");
        }

        WorkflowVersion targetVersion = versionRepository
            .findByWorkflowIdAndVersionNumber(workflow.getId(), targetVersionNumber)
            .orElseThrow(() -> new ResourceNotFoundException("Workflow version v" + targetVersionNumber + " not found"));

        WorkflowVersionResponse snapshot = buildVersionResponse(targetVersion);
        WorkflowValidationResponse validation = validationService.validate(
            organizationId,
            workflow.getName(),
            snapshot.slaConfig(),
            snapshot.form(),
            snapshot.steps(),
            snapshot.transitions()
        );
        if (!validation.valid()) {
            throw new WorkflowValidationException(
                "Cannot rollback to v" + targetVersionNumber + ": validation failed with " + validation.errors().size() + " error(s).",
                validation
            );
        }

        // Preserve all existing published snapshots immutably; create a new published version
        List<WorkflowVersion> previousPublished = versionRepository.findByWorkflowIdAndStatus(
            workflow.getId(), WorkflowVersionStatus.PUBLISHED
        );
        for (WorkflowVersion prev : previousPublished) {
            prev.setStatus(WorkflowVersionStatus.ARCHIVED);
            versionRepository.save(prev);
        }

        User actor = findActor(organizationId, principal.getId());
        int nextVersionNum = workflow.getCurrentVersionNumber() + 1;

        WorkflowVersion rolledBackVersion = new WorkflowVersion();
        rolledBackVersion.setWorkflow(workflow);
        rolledBackVersion.setVersionNumber(nextVersionNum);
        rolledBackVersion.setStatus(WorkflowVersionStatus.PUBLISHED);
        rolledBackVersion.setCreatedBy(actor);
        rolledBackVersion.setPublishedBy(actor);
        rolledBackVersion.setPublishedAt(Instant.now());
        rolledBackVersion.setSlaConfigJson(targetVersion.getSlaConfigJson());
        WorkflowVersion savedVersion = versionRepository.save(rolledBackVersion);

        persistVersionDefinition(
            organizationId,
            savedVersion,
            snapshot.form(),
            snapshot.steps() != null ? snapshot.steps() : List.of(),
            snapshot.transitions() != null ? snapshot.transitions() : List.of()
        );

        workflow.setCurrentVersionNumber(nextVersionNum);
        workflow.setPublishedVersionNumber(nextVersionNum);
        workflow.setStatus(WorkflowStatus.PUBLISHED);
        workflow.setUpdatedBy(actor);
        Workflow savedWorkflow = workflowRepository.save(workflow);

        NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
            .organizationId(organizationId)
            .recipientUserId(actor.getId())
            .recipientEmail(actor.getEmail())
            .recipientName(actor.getFullName())
            .type(NotificationType.WORKFLOW_PUBLISHED)
            .priority(NotificationPriority.NORMAL)
            .title("Workflow rolled back & published: " + savedWorkflow.getName())
            .message("Rolled back configuration from v" + targetVersionNumber + " and published as v" + nextVersionNum + ".")
            .relatedWorkflowId(savedWorkflow.getId())
            .actionUrl("/pages/workflows.html")
            .dedupKey("wf-rb:" + savedWorkflow.getId() + ":v" + nextVersionNum)
            .build());

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(organizationId)
            .actorUserId(actor.getId())
            .actorName(actor.getFullName())
            .actorRole(principal.getAuthorities().toString())
            .action("WORKFLOW_ROLLED_BACK")
            .entityType("WORKFLOW")
            .entityId(savedWorkflow.getId().toString())
            .entityDisplay(savedWorkflow.getName())
            .outcome(AuditOutcome.SUCCESS)
            .previousState("version=" + (nextVersionNum - 1))
            .newState("status=PUBLISHED,version=" + nextVersionNum + ",fromVersion=" + targetVersionNumber)
            .build());

        log.info("Rolled back workflow id={} from v{} to new published v{} by={} orgId={}",
            savedWorkflow.getId(), targetVersionNumber, nextVersionNum, actor.getId(), organizationId);

        return buildWorkflowResponse(savedWorkflow, savedVersion);
    }

    private void clearVersionDefinition(UUID versionId) {
        transitionRepository.deleteByWorkflowVersionId(versionId);
        stepRepository.deleteByWorkflowVersionId(versionId);
        formDefinitionRepository.findByWorkflowVersionId(versionId).ifPresent(formDef -> {
            formFieldRepository.deleteByFormDefinitionId(formDef.getId());
            formDefinitionRepository.delete(formDef);
        });
        entityManager.flush();
    }

    private void persistVersionDefinition(
        UUID organizationId,
        WorkflowVersion version,
        FormDefinitionDto formDto,
        List<WorkflowStepDto> stepDtos,
        List<WorkflowTransitionDto> transitionDtos
    ) {
        // Persist dynamic form definition & fields
        FormDefinitionDto effectiveForm = formDto != null
            ? formDto
            : new FormDefinitionDto(null, "Request Details", null, List.of());

        WorkflowFormDefinition formDef = new WorkflowFormDefinition();
        formDef.setWorkflowVersion(version);
        formDef.setTitle(effectiveForm.title());
        formDef.setDescription(effectiveForm.description());
        WorkflowFormDefinition savedFormDef = formDefinitionRepository.save(formDef);

        Set<String> seenFieldKeys = new HashSet<>();
        int fieldOrder = 0;
        for (FormFieldDto fieldDto : effectiveForm.fields()) {
            String lowerKey = fieldDto.fieldKey().toLowerCase(Locale.ROOT);
            if (!seenFieldKeys.add(lowerKey)) {
                throw new BadRequestException("Duplicate form field key: " + fieldDto.fieldKey());
            }
            WorkflowFormField field = new WorkflowFormField();
            field.setFormDefinition(savedFormDef);
            field.setFieldKey(fieldDto.fieldKey());
            field.setLabel(fieldDto.label());
            field.setFieldType(fieldDto.fieldType());
            field.setDescription(fieldDto.description());
            field.setPlaceholder(fieldDto.placeholder());
            field.setDefaultValue(fieldDto.defaultValue());
            field.setRequired(fieldDto.required());
            field.setOptionsJson(
                fieldDto.options() == null || fieldDto.options().isEmpty()
                    ? null
                    : jsonMapper.writeJson(fieldDto.options())
            );
            field.setValidationJson(jsonMapper.writeJson(fieldDto.validation()));
            field.setDisplayOrder(fieldOrder++);
            formFieldRepository.save(field);
        }

        // Persist workflow steps
        Map<String, WorkflowStep> persistedSteps = new HashMap<>();
        int stepOrder = 0;
        for (WorkflowStepDto stepDto : stepDtos) {
            if (persistedSteps.containsKey(stepDto.stepKey())) {
                throw new BadRequestException("Duplicate workflow step key: " + stepDto.stepKey());
            }

            WorkflowStep step = new WorkflowStep();
            step.setWorkflowVersion(version);
            step.setStepKey(stepDto.stepKey());
            step.setName(stepDto.name());
            step.setDescription(stepDto.description());
            step.setStepType(stepDto.stepType());
            step.setStepOrder(stepOrder++);
            step.setAssigneeType(stepDto.assigneeType());
            step.setApprovalPolicy(stepDto.approvalPolicy());
            step.setApprovalDeadlineHours(stepDto.approvalDeadlineHours());
            step.setRequired(Boolean.TRUE.equals(stepDto.required()));
            step.setAllowReassignment(Boolean.TRUE.equals(stepDto.allowReassignment()));
            step.setConfigJson(jsonMapper.writeJson(stepDto.config()));
            step.setPosX(stepDto.posX());
            step.setPosY(stepDto.posY());

            if (stepDto.assigneeRole() != null) {
                Role role = roleRepository.findByName(stepDto.assigneeRole())
                    .orElseThrow(() -> new BadRequestException("Assignee role not found: " + stepDto.assigneeRole()));
                step.setAssigneeRole(role);
            }
            if (stepDto.assigneeUserId() != null) {
                User assignee = userRepository.findByIdAndOrganizationId(stepDto.assigneeUserId(), organizationId)
                    .orElseThrow(() -> new BadRequestException("Assigned approver user not found in your organization"));
                step.setAssigneeUser(assignee);
            }

            WorkflowStep savedStep = stepRepository.save(step);
            persistedSteps.put(savedStep.getStepKey(), savedStep);
        }

        // Persist transitions
        int priority = 0;
        for (WorkflowTransitionDto tDto : transitionDtos) {
            WorkflowStep fromStep = persistedSteps.get(tDto.fromStepKey());
            WorkflowStep toStep = persistedSteps.get(tDto.toStepKey());
            if (fromStep == null || toStep == null) {
                throw new BadRequestException(
                    "Transition references unknown step key: " + tDto.fromStepKey() + " -> " + tDto.toStepKey()
                );
            }
            WorkflowTransition transition = new WorkflowTransition();
            transition.setWorkflowVersion(version);
            transition.setFromStep(fromStep);
            transition.setToStep(toStep);
            transition.setLabel(tDto.label());
            transition.setRouteType(tDto.routeType());
            transition.setConditionGroupJson(jsonMapper.writeJson(tDto.conditionGroup()));
            transition.setPriorityOrder(priority++);
            transitionRepository.save(transition);
        }
    }

    private WorkflowSummaryResponse toSummary(Workflow w, boolean preferPublished) {
        int versionNum = preferPublished && w.getPublishedVersionNumber() != null
            ? w.getPublishedVersionNumber()
            : w.getCurrentVersionNumber();
        WorkflowVersion ver = versionRepository.findByWorkflowIdAndVersionNumber(w.getId(), versionNum).orElse(null);

        int stepCount = 0;
        int fieldCount = 0;
        if (ver != null) {
            stepCount = stepRepository.findByWorkflowVersionIdWithAssignees(ver.getId()).size();
            fieldCount = formDefinitionRepository.findByWorkflowVersionId(ver.getId())
                .map(fd -> formFieldRepository.findByFormDefinitionIdOrderByDisplayOrderAsc(fd.getId()).size())
                .orElse(0);
        }

        return new WorkflowSummaryResponse(
            w.getId(),
            w.getName(),
            w.getCode(),
            w.getDescription(),
            w.getCategory(),
            w.getStatus(),
            w.getCurrentVersionNumber(),
            w.getPublishedVersionNumber(),
            stepCount,
            fieldCount,
            w.getUpdatedBy().getFullName(),
            w.getCreatedAt(),
            w.getUpdatedAt()
        );
    }

    private WorkflowResponse buildWorkflowResponse(Workflow workflow, WorkflowVersion activeVersion) {
        return new WorkflowResponse(
            workflow.getId(),
            workflow.getOrganization().getId(),
            workflow.getName(),
            workflow.getCode(),
            workflow.getDescription(),
            workflow.getCategory(),
            workflow.getStatus(),
            workflow.getCurrentVersionNumber(),
            workflow.getPublishedVersionNumber(),
            workflow.getCreatedBy().getId(),
            workflow.getCreatedBy().getFullName(),
            workflow.getUpdatedBy().getId(),
            workflow.getUpdatedBy().getFullName(),
            workflow.getCreatedAt(),
            workflow.getUpdatedAt(),
            buildVersionResponse(activeVersion)
        );
    }

    private WorkflowVersionResponse buildVersionResponse(WorkflowVersion version) {
        SlaConfigDto slaConfig = jsonMapper.readSlaConfig(version.getSlaConfigJson());

        FormDefinitionDto formDto = formDefinitionRepository.findByWorkflowVersionId(version.getId())
            .map(fd -> {
                List<FormFieldDto> fields = formFieldRepository
                    .findByFormDefinitionIdOrderByDisplayOrderAsc(fd.getId())
                    .stream()
                    .map(f -> new FormFieldDto(
                        f.getId(),
                        f.getFieldKey(),
                        f.getLabel(),
                        f.getFieldType(),
                        f.getDescription(),
                        f.getPlaceholder(),
                        f.getDefaultValue(),
                        f.isRequired(),
                        jsonMapper.readStringList(f.getOptionsJson()),
                        jsonMapper.readFieldValidation(f.getValidationJson()),
                        f.getDisplayOrder()
                    ))
                    .toList();
                return new FormDefinitionDto(fd.getId(), fd.getTitle(), fd.getDescription(), fields);
            })
            .orElse(new FormDefinitionDto(null, "Request Details", null, List.of()));

        List<WorkflowStepDto> stepDtos = stepRepository.findByWorkflowVersionIdWithAssignees(version.getId())
            .stream()
            .map(s -> new WorkflowStepDto(
                s.getId(),
                s.getStepKey(),
                s.getName(),
                s.getDescription(),
                s.getStepType(),
                s.getStepOrder(),
                s.getAssigneeType(),
                s.getAssigneeRole() != null ? s.getAssigneeRole().getName() : null,
                s.getAssigneeUser() != null ? s.getAssigneeUser().getId() : null,
                s.getAssigneeUser() != null ? s.getAssigneeUser().getFullName() : null,
                s.getApprovalPolicy(),
                s.getApprovalDeadlineHours(),
                s.isRequired(),
                s.isAllowReassignment(),
                jsonMapper.readMap(s.getConfigJson()),
                s.getPosX(),
                s.getPosY()
            ))
            .toList();

        List<WorkflowTransitionDto> transitionDtos = transitionRepository
            .findByWorkflowVersionIdWithSteps(version.getId())
            .stream()
            .map(t -> {
                ConditionGroupDto cond = jsonMapper.readConditionGroup(t.getConditionGroupJson());
                return new WorkflowTransitionDto(
                    t.getId(),
                    t.getFromStep().getStepKey(),
                    t.getToStep().getStepKey(),
                    t.getLabel(),
                    t.getRouteType(),
                    cond,
                    t.getPriorityOrder()
                );
            })
            .toList();

        return new WorkflowVersionResponse(
            version.getId(),
            version.getVersionNumber(),
            version.getStatus(),
            slaConfig,
            formDto,
            stepDtos,
            transitionDtos,
            version.getPublishedBy() != null ? version.getPublishedBy().getId() : null,
            version.getPublishedBy() != null ? version.getPublishedBy().getFullName() : null,
            version.getPublishedAt(),
            version.getCreatedBy().getId(),
            version.getCreatedBy().getFullName(),
            version.getCreatedAt(),
            version.getUpdatedAt()
        );
    }

    private Workflow findWorkflowInOrg(UUID organizationId, UUID workflowId) {
        return workflowRepository.findByIdAndOrganizationIdWithDetails(workflowId, organizationId)
            .orElseThrow(() -> new ResourceNotFoundException("Workflow not found"));
    }

    private User findActor(UUID organizationId, UUID userId) {
        return userRepository.findByIdAndOrganizationId(userId, organizationId)
            .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found in organization"));
    }

    private String resolveUniqueCode(UUID organizationId, String requestedCode, String name) {
        if (requestedCode != null) {
            if (workflowRepository.existsByOrganizationIdAndCodeIgnoreCase(organizationId, requestedCode)) {
                throw new ConflictException("A workflow with code '" + requestedCode + "' already exists");
            }
            return requestedCode;
        }
        String base = SlugUtils.toCodeBase(name, "WF", 60);
        if (!workflowRepository.existsByOrganizationIdAndCodeIgnoreCase(organizationId, base)) {
            return base;
        }
        return base + "_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
    }

    private static boolean isAdminOrManager(CustomUserDetails principal) {
        Set<String> roles = principal.getRoleNames();
        return roles.contains(RoleName.ADMIN.name()) || roles.contains(RoleName.MANAGER.name());
    }

    private static List<WorkflowStepDto> defaultInitialSteps() {
        return List.of(
            new WorkflowStepDto(
                null, "start", "Request Submitted", "Entry point when a requester submits this form",
                StepType.START, 0, null, null, null, null, null, null, true, false, null, 0, 0
            ),
            new WorkflowStepDto(
                null, "end", "Request Completed", "Workflow completion state",
                StepType.END, 1, null, null, null, null, null, null, true, false, null, 0, 180
            )
        );
    }

    private static List<WorkflowTransitionDto> defaultInitialTransitions() {
        return List.of(
            new WorkflowTransitionDto(null, "start", "end", "Next", TransitionRouteType.NEXT, null, 0)
        );
    }
}
