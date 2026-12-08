package com.flowforge.workflow;

import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.SlugUtils;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.workflow.dto.CreateWorkflowTemplateRequest;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowResponse;
import com.flowforge.workflow.dto.WorkflowTemplateResponse;
import com.flowforge.workflow.dto.WorkflowVersionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WorkflowTemplateService {

    private final WorkflowTemplateRepository templateRepository;
    private final WorkflowRepository workflowRepository;
    private final WorkflowService workflowService;
    private final WorkflowJsonMapper jsonMapper;

    @Transactional(readOnly = true)
    public List<WorkflowTemplateResponse> listTemplates(
        UUID organizationId,
        String category,
        String tag,
        String search,
        boolean orgOnly
    ) {
        String normCat = category == null || category.isBlank() ? null : category.trim().toLowerCase(Locale.ROOT);
        String normTag = tag == null || tag.isBlank() ? null : tag.trim().toLowerCase(Locale.ROOT);
        String normSearch = search == null || search.isBlank() ? null : search.trim().toLowerCase(Locale.ROOT);

        return templateRepository.findVisibleToOrganization(organizationId)
            .stream()
            .filter(t -> !orgOnly || organizationId.equals(t.getOrganizationId()))
            .filter(t -> normCat == null || (t.getCategory() != null && t.getCategory().toLowerCase(Locale.ROOT).contains(normCat)))
            .filter(t -> normTag == null || parseTags(t.getTags()).stream().anyMatch(tg -> tg.toLowerCase(Locale.ROOT).contains(normTag)))
            .filter(t -> normSearch == null
                || t.getName().toLowerCase(Locale.ROOT).contains(normSearch)
                || t.getDescription().toLowerCase(Locale.ROOT).contains(normSearch)
                || (t.getTags() != null && t.getTags().toLowerCase(Locale.ROOT).contains(normSearch)))
            .map(this::toResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public WorkflowTemplateResponse getTemplate(UUID organizationId, UUID templateId) {
        return toResponse(findVisibleTemplate(organizationId, templateId));
    }

    @Transactional
    public WorkflowResponse createWorkflowFromTemplate(CustomUserDetails principal, UUID templateId) {
        WorkflowTemplate template = findVisibleTemplate(principal.getOrganizationId(), templateId);
        WorkflowRequest def = jsonMapper.readWorkflowRequest(template.getDefinitionJson());

        // Templates always instantiate an editable DRAFT workflow (never auto-published).
        WorkflowRequest draftRequest = new WorkflowRequest(
            def.name(),
            null,
            def.description(),
            def.category(),
            def.slaConfig(),
            def.form(),
            def.steps(),
            def.transitions()
        );
        return workflowService.createWorkflow(principal, draftRequest);
    }

    @Transactional
    public WorkflowTemplateResponse createOrgTemplate(
        CustomUserDetails principal,
        CreateWorkflowTemplateRequest request
    ) {
        UUID orgId = principal.getOrganizationId();
        WorkflowRequest definition = request.definition();
        String name = request.name();
        String description = request.description();
        String category = request.category();

        if (request.sourceWorkflowId() != null) {
            Workflow wf = workflowRepository.findByIdAndOrganizationIdWithDetails(request.sourceWorkflowId(), orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Source workflow not found"));
            WorkflowResponse wfDetail = workflowService.getWorkflow(principal, wf.getId());
            WorkflowVersionResponse ver = wfDetail.activeVersion();
            definition = new WorkflowRequest(
                name != null && !name.isBlank() ? name.trim() : wf.getName(),
                null,
                description != null && !description.isBlank() ? description.trim() : wf.getDescription(),
                category != null && !category.isBlank() ? category.trim() : wf.getCategory(),
                ver.slaConfig(),
                ver.form(),
                ver.steps(),
                ver.transitions()
            );
        }

        if (definition == null) {
            throw new BadRequestException("Provide either sourceWorkflowId or a workflow definition.");
        }
        String finalName = name != null && !name.isBlank() ? name.trim() : definition.name();
        if (finalName == null || finalName.isBlank()) {
            throw new BadRequestException("Template name is required.");
        }
        String finalDesc = description != null && !description.isBlank()
            ? description.trim()
            : (definition.description() != null && !definition.description().isBlank()
                ? definition.description()
                : "Organization custom workflow template");
        String finalCat = category != null && !category.isBlank()
            ? category.trim()
            : (definition.category() != null && !definition.category().isBlank() ? definition.category() : "GENERAL");

        String code = "ORG_TPL_" + SlugUtils.toSlugBase(finalName, "TPL", 40)
            .toUpperCase(Locale.ROOT).replace('-', '_') + "_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);

        WorkflowTemplate tpl = new WorkflowTemplate();
        tpl.setOrganizationId(orgId);
        tpl.setCreatedByUserId(principal.getId());
        tpl.setPublicTemplate(false);
        tpl.setCode(code);
        tpl.setName(finalName);
        tpl.setDescription(finalDesc);
        tpl.setCategory(finalCat);
        tpl.setTags(joinTags(request.tags()));
        tpl.setStepCount(definition.steps() != null ? definition.steps().size() : 0);
        tpl.setDefinitionJson(jsonMapper.writeJson(definition));
        tpl.setActive(true);

        return toResponse(templateRepository.save(tpl));
    }

    @Transactional
    public void deleteOrgTemplate(CustomUserDetails principal, UUID templateId) {
        WorkflowTemplate tpl = findVisibleTemplate(principal.getOrganizationId(), templateId);
        if (tpl.isPublicTemplate() || !principal.getOrganizationId().equals(tpl.getOrganizationId())) {
            throw new BadRequestException("Only private templates owned by your organization can be deleted.");
        }
        tpl.setActive(false);
        templateRepository.save(tpl);
    }

    private WorkflowTemplate findVisibleTemplate(UUID organizationId, UUID templateId) {
        WorkflowTemplate template = templateRepository.findByIdAndActiveTrue(templateId)
            .orElseThrow(() -> new ResourceNotFoundException("Workflow template not found"));
        if (!template.isPublicTemplate() && !organizationId.equals(template.getOrganizationId())) {
            throw new ResourceNotFoundException("Workflow template not found");
        }
        return template;
    }

    private WorkflowTemplateResponse toResponse(WorkflowTemplate template) {
        WorkflowRequest def = jsonMapper.readWorkflowRequest(template.getDefinitionJson());
        int fieldCount = def.form() != null && def.form().fields() != null ? def.form().fields().size() : 0;
        return new WorkflowTemplateResponse(
            NullSafe.uuid(template.getId()),
            template.getCode(),
            template.getName(),
            template.getDescription(),
            template.getCategory(),
            template.getStepCount(),
            fieldCount,
            template.getOrganizationId(),
            template.isPublicTemplate(),
            parseTags(template.getTags()),
            def
        );
    }

    private List<String> parseTags(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .distinct()
            .toList();
    }

    private String joinTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return null;
        }
        return tags.stream()
            .filter(t -> t != null && !t.isBlank())
            .map(String::trim)
            .distinct()
            .limit(10)
            .reduce((a, b) -> a + "," + b)
            .orElse(null);
    }
}
