package com.flowforge.workflow;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.workflow.dto.CreateWorkflowTemplateRequest;
import com.flowforge.workflow.dto.WorkflowTemplateResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/workflow-templates")
@RequiredArgsConstructor
@Tag(name = "Workflow Templates", description = "Workflow Templates Marketplace (public & organization-private)")
public class WorkflowTemplateController {

    private final WorkflowTemplateService templateService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Search and filter public + organization-private workflow templates")
    public ResponseEntity<ApiResponse<List<WorkflowTemplateResponse>>> listTemplates(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) String category,
        @RequestParam(required = false) String tag,
        @RequestParam(required = false) String search,
        @RequestParam(defaultValue = "false") boolean orgOnly
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Workflow templates fetched successfully",
                templateService.listTemplates(principal.getOrganizationId(), category, tag, search, orgOnly)
            )
        );
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Preview a workflow template definition by ID (enforces private template isolation)")
    public ResponseEntity<ApiResponse<WorkflowTemplateResponse>> getTemplate(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID id
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Workflow template fetched successfully", templateService.getTemplate(principal.getOrganizationId(), id))
        );
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "Save a private organization-specific workflow template (ADMIN/MANAGER)")
    public ResponseEntity<ApiResponse<WorkflowTemplateResponse>> createOrgTemplate(
        @AuthenticationPrincipal CustomUserDetails principal,
        @Valid @RequestBody CreateWorkflowTemplateRequest request
    ) {
        WorkflowTemplateResponse created = templateService.createOrgTemplate(principal, request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Organization workflow template saved", created));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Delete a private organization workflow template (ADMIN only)")
    public ResponseEntity<ApiResponse<Void>> deleteOrgTemplate(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID id
    ) {
        templateService.deleteOrgTemplate(principal, id);
        return ResponseEntity.ok(ApiResponse.ok("Organization workflow template deleted", null));
    }
}
