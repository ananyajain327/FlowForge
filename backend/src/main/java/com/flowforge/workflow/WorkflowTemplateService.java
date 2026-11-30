package com.flowforge.workflow;

import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.util.NullSafe;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowResponse;
import com.flowforge.workflow.dto.WorkflowTemplateResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WorkflowTemplateService {

    private final WorkflowTemplateRepository templateRepository;
    private final WorkflowService workflowService;
    private final WorkflowJsonMapper jsonMapper;

    @Transactional(readOnly = true)
    public List<WorkflowTemplateResponse> listTemplates() {
        return templateRepository.findByActiveTrueOrderByCategoryAscNameAsc()
            .stream()
            .map(this::toResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public WorkflowTemplateResponse getTemplate(UUID templateId) {
        WorkflowTemplate template = templateRepository.findByIdAndActiveTrue(templateId)
            .orElseThrow(() -> new ResourceNotFoundException("Workflow template not found"));
        return toResponse(template);
    }

    @Transactional
    public WorkflowResponse createWorkflowFromTemplate(CustomUserDetails principal, UUID templateId) {
        WorkflowTemplate template = templateRepository.findByIdAndActiveTrue(templateId)
            .orElseThrow(() -> new ResourceNotFoundException("Workflow template not found"));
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
            def
        );
    }
}
