package com.flowforge.sla.service;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.response.PageResponse;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.sla.EscalationTargetType;
import com.flowforge.sla.dto.EscalationRuleDto;
import com.flowforge.sla.dto.SlaPolicyRequest;
import com.flowforge.sla.dto.SlaPolicyResponse;
import com.flowforge.sla.entity.SlaEscalationRule;
import com.flowforge.sla.entity.SlaPolicy;
import com.flowforge.sla.repository.SlaEscalationRuleRepository;
import com.flowforge.sla.repository.SlaPolicyRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.Workflow;
import com.flowforge.workflow.WorkflowJsonMapper;
import com.flowforge.workflow.WorkflowRepository;
import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflow.WorkflowStepRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SlaPolicyService {

    private static final Map<String, String> ALLOWED_SORT_FIELDS = Map.of(
        "name", "name",
        "createdAt", "createdAt",
        "updatedAt", "updatedAt"
    );

    private final SlaPolicyRepository policyRepository;
    private final SlaEscalationRuleRepository ruleRepository;
    private final WorkflowRepository workflowRepository;
    private final WorkflowStepRepository stepRepository;
    private final UserRepository userRepository;
    private final WorkflowJsonMapper workflowJsonMapper;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public SlaPolicyResponse createPolicy(CustomUserDetails principal, SlaPolicyRequest req) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        SlaPolicy policy = new SlaPolicy();
        policy.setOrganizationId(orgId);
        applyRequest(policy, req, orgId);
        policy = policyRepository.save(Objects.requireNonNull(policy));
        saveRules(policy, req.escalationRules(), orgId);
        publishPolicyAudit(principal, policy, "SLA_CREATED");
        return getPolicy(principal, policy.getId());
    }

    @Transactional
    public SlaPolicyResponse updatePolicy(CustomUserDetails principal, UUID policyId, SlaPolicyRequest req) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        SlaPolicy policy = policyRepository.findByIdAndOrganizationIdWithDetails(policyId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("SLA policy not found"));
        applyRequest(policy, req, orgId);
        policyRepository.save(Objects.requireNonNull(policy));
        ruleRepository.deleteBySlaPolicyId(policy.getId());
        saveRules(policy, req.escalationRules(), orgId);
        publishPolicyAudit(principal, policy, "SLA_MODIFIED");
        return getPolicy(principal, policy.getId());
    }

    @Transactional
    public SlaPolicyResponse updateStatus(CustomUserDetails principal, UUID policyId, boolean active) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        SlaPolicy policy = policyRepository.findByIdAndOrganizationIdWithDetails(policyId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("SLA policy not found"));
        policy.setActive(active);
        policyRepository.save(policy);
        publishPolicyAudit(principal, policy, "SLA_MODIFIED");
        return getPolicy(principal, policy.getId());
    }

    @Transactional
    public void deletePolicy(CustomUserDetails principal, UUID policyId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        SlaPolicy policy = policyRepository.findByIdAndOrganizationIdWithDetails(policyId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("SLA policy not found"));
        ruleRepository.deleteBySlaPolicyId(policy.getId());
        policyRepository.delete(policy);
    }

    @Transactional(readOnly = true)
    public SlaPolicyResponse getPolicy(CustomUserDetails principal, UUID policyId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        SlaPolicy policy = policyRepository.findByIdAndOrganizationIdWithDetails(policyId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("SLA policy not found"));
        return toResponse(policy);
    }

    @Transactional(readOnly = true)
    public PageResponse<SlaPolicyResponse> listPolicies(
        CustomUserDetails principal,
        Boolean active,
        UUID workflowId,
        String search,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "updatedAt", Sort.Direction.DESC
        );
        Page<SlaPolicy> result = policyRepository.searchPolicies(
            orgId, active, workflowId, PaginationUtils.normalizeSearch(search), pageable
        );
        return PageResponse.from(result.map(this::toResponse));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private void applyRequest(SlaPolicy policy, SlaPolicyRequest req, UUID orgId) {
        Workflow workflow = null;
        if (req.workflowId() != null) {
            workflow = workflowRepository.findByIdAndOrganizationIdWithDetails(req.workflowId(), orgId)
                .orElseThrow(() -> new BadRequestException("Workflow not found in your organization"));
        }

        WorkflowStep step = null;
        if (req.workflowStepId() != null) {
            step = stepRepository.findById(NullSafe.uuid(req.workflowStepId()))
                .orElseThrow(() -> new BadRequestException("Workflow step not found"));
            if (!step.getWorkflowVersion().getWorkflow().getOrganization().getId().equals(orgId)) {
                throw new BadRequestException("Workflow step does not belong to your organization");
            }
            if (workflow == null) {
                workflow = step.getWorkflowVersion().getWorkflow();
            }
        }

        policy.setName(req.name());
        policy.setDescription(req.description());
        policy.setWorkflow(workflow);
        policy.setWorkflowStep(step);
        policy.setDurationValue(req.durationValue());
        policy.setDurationUnit(req.durationUnit());
        policy.setWarningThresholdPercent(req.warningThresholdPercent());
        policy.setPriorityDurationsJson(workflowJsonMapper.writeJson(req.priorityDurations()));
        policy.setEscalationEnabled(req.escalationEnabled());
        policy.setMaxEscalationLevel(req.maxEscalationLevel());
        if (req.active() != null) {
            policy.setActive(req.active());
        }
    }

    private void saveRules(SlaPolicy policy, List<EscalationRuleDto> rules, UUID orgId) {
        if (rules == null || rules.isEmpty()) {
            return;
        }
        for (EscalationRuleDto dto : rules) {
            if (dto.targetType() == EscalationTargetType.SPECIFIC_USER && dto.targetUserId() == null) {
                throw new BadRequestException(
                    "targetUserId is required for SPECIFIC_USER escalation at level " + dto.escalationLevel());
            }
            User targetUser = null;
            if (dto.targetUserId() != null) {
                targetUser = userRepository.findByIdAndOrganizationId(dto.targetUserId(), orgId)
                    .orElseThrow(() -> new BadRequestException("Escalation target user not found in organization"));
                if (!targetUser.isActive()) {
                    throw new BadRequestException("Escalation target user is inactive");
                }
            }
            SlaEscalationRule rule = new SlaEscalationRule();
            rule.setSlaPolicy(policy);
            rule.setOrganizationId(orgId);
            rule.setEscalationLevel(dto.escalationLevel());
            rule.setDelayAfterDeadlineMinutes(dto.delayAfterDeadlineMinutes());
            rule.setTargetType(dto.targetType());
            rule.setTargetUser(targetUser);
            rule.setReassignTask(dto.reassignTask());
            ruleRepository.save(rule);
        }
    }

    private SlaPolicyResponse toResponse(SlaPolicy p) {
        List<EscalationRuleDto> rules = ruleRepository
            .findBySlaPolicyIdOrderByEscalationLevelAsc(p.getId())
            .stream()
            .map(r -> new EscalationRuleDto(
                r.getId(),
                r.getEscalationLevel(),
                r.getDelayAfterDeadlineMinutes(),
                r.getTargetType(),
                r.getTargetUser() != null ? r.getTargetUser().getId() : null,
                r.getTargetUser() != null ? r.getTargetUser().getFullName() : null,
                r.isReassignTask()
            ))
            .toList();

        Map<String, Object> rawPriority = workflowJsonMapper.readMap(p.getPriorityDurationsJson());
        Map<String, Integer> priorityDurations = new LinkedHashMap<>();
        rawPriority.forEach((k, v) -> {
            if (v instanceof Number n) {
                priorityDurations.put(k, n.intValue());
            }
        });

        return new SlaPolicyResponse(
            p.getId(),
            p.getOrganizationId(),
            p.getName(),
            p.getDescription(),
            p.getWorkflow() != null ? p.getWorkflow().getId() : null,
            p.getWorkflow() != null ? p.getWorkflow().getName() : null,
            p.getWorkflowStep() != null ? p.getWorkflowStep().getId() : null,
            p.getWorkflowStep() != null ? p.getWorkflowStep().getName() : null,
            p.getDurationValue(),
            p.getDurationUnit(),
            p.getWarningThresholdPercent(),
            priorityDurations,
            p.isEscalationEnabled(),
            p.getMaxEscalationLevel(),
            p.isActive(),
            rules,
            p.getCreatedAt(),
            p.getUpdatedAt()
        );
    }

    private void publishPolicyAudit(CustomUserDetails principal, SlaPolicy policy, String action) {
        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(policy.getOrganizationId())
            .actorUserId(principal.getId())
            .actorName(principal.getUsername())
            .actorRole(principal.getAuthorities().toString())
            .action(action)
            .entityType("SLA")
            .entityId(policy.getId().toString())
            .entityDisplay(policy.getName())
            .outcome(AuditOutcome.SUCCESS)
            .newState("active=" + policy.isActive() + ",duration=" + policy.getDurationValue() + " " + policy.getDurationUnit())
            .build());
    }
}
