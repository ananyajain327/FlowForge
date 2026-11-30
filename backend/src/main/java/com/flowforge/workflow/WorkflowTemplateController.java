package com.flowforge.workflow;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.workflow.dto.WorkflowTemplateResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/workflow-templates")
@RequiredArgsConstructor
@Tag(name = "Workflow Templates", description = "Predefined workflow templates for rapid setup")
public class WorkflowTemplateController {

    private final WorkflowTemplateService templateService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "List all active predefined workflow templates")
    public ResponseEntity<ApiResponse<List<WorkflowTemplateResponse>>> listTemplates() {
        return ResponseEntity.ok(
            ApiResponse.ok("Workflow templates fetched successfully", templateService.listTemplates())
        );
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Preview a workflow template definition by ID")
    public ResponseEntity<ApiResponse<WorkflowTemplateResponse>> getTemplate(@PathVariable UUID id) {
        return ResponseEntity.ok(
            ApiResponse.ok("Workflow template fetched successfully", templateService.getTemplate(id))
        );
    }
}
