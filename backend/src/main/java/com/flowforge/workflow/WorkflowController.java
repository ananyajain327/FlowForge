package com.flowforge.workflow;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.response.PageResponse;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.workflow.dto.UpdateWorkflowStatusRequest;
import com.flowforge.workflow.dto.WorkflowDashboardResponse;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowResponse;
import com.flowforge.workflow.dto.WorkflowSummaryResponse;
import com.flowforge.workflow.dto.WorkflowValidationResponse;
import com.flowforge.workflow.dto.WorkflowVersionCompareResponse;
import com.flowforge.workflow.dto.WorkflowVersionResponse;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/workflows")
@RequiredArgsConstructor
@Tag(name = "Workflows", description = "Visual workflow configuration, validation, versioning, and publishing")
public class WorkflowController {

    private final WorkflowService workflowService;
    private final WorkflowTemplateService templateService;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a new draft workflow (ADMIN only)")
    public ResponseEntity<ApiResponse<WorkflowResponse>> createWorkflow(
        @Valid @RequestBody WorkflowRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        WorkflowResponse created = workflowService.createWorkflow(principal, request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Workflow draft created successfully", created));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "List organization workflows with search, category/status filters, and pagination")
    public ResponseEntity<ApiResponse<PageResponse<WorkflowSummaryResponse>>> listWorkflows(
        @RequestParam(required = false) String search,
        @RequestParam(required = false) String category,
        @RequestParam(required = false) WorkflowStatus status,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "updatedAt") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Workflows fetched successfully",
                workflowService.listWorkflows(principal, search, category, status, page, size, sortBy, sortDir)
            )
        );
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "Get workflow summary metrics and recently updated workflows")
    public ResponseEntity<ApiResponse<WorkflowDashboardResponse>> getDashboard(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Workflow dashboard fetched successfully",
                workflowService.getDashboard(principal.getOrganizationId())
            )
        );
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get workflow details and active version configuration")
    public ResponseEntity<ApiResponse<WorkflowResponse>> getWorkflow(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Workflow fetched successfully", workflowService.getWorkflow(principal, id))
        );
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update a workflow draft or create a new draft version if published (ADMIN only)")
    public ResponseEntity<ApiResponse<WorkflowResponse>> updateWorkflow(
        @PathVariable UUID id,
        @Valid @RequestBody WorkflowRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Workflow saved successfully", workflowService.updateWorkflow(principal, id, request))
        );
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Delete a draft workflow or archive a workflow with published history (ADMIN only)")
    public ResponseEntity<ApiResponse<Void>> deleteWorkflow(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        workflowService.deleteWorkflow(principal, id);
        return ResponseEntity.ok(ApiResponse.ok("Workflow removed/archived successfully", null));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Archive or restore workflow status (ADMIN only)")
    public ResponseEntity<ApiResponse<WorkflowResponse>> updateStatus(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateWorkflowStatusRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Workflow status updated successfully", workflowService.updateStatus(principal, id, request))
        );
    }

    @PostMapping("/{id}/validate")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Validate workflow steps, conditions, and dynamic form schema before publishing (ADMIN only)")
    public ResponseEntity<ApiResponse<WorkflowValidationResponse>> validateWorkflow(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Workflow validation completed",
                workflowService.validateWorkflow(principal.getOrganizationId(), id)
            )
        );
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Validate and publish the active draft version as an immutable snapshot (ADMIN only)")
    public ResponseEntity<ApiResponse<WorkflowResponse>> publishWorkflow(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Workflow published successfully", workflowService.publishWorkflow(principal, id))
        );
    }

    @PostMapping("/{id}/duplicate")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Duplicate an existing workflow as a new editable draft (ADMIN only)")
    public ResponseEntity<ApiResponse<WorkflowResponse>> duplicateWorkflow(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        WorkflowResponse duplicated = workflowService.duplicateWorkflow(principal, id);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Workflow duplicated successfully", duplicated));
    }

    @GetMapping("/{id}/versions")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "List workflow version history")
    public ResponseEntity<ApiResponse<List<WorkflowVersionResponse>>> listVersions(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Workflow versions fetched successfully", workflowService.listVersions(principal, id))
        );
    }

    @GetMapping("/{id}/versions/compare")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Compare two versions of a workflow")
    public ResponseEntity<ApiResponse<WorkflowVersionCompareResponse>> compareVersions(
        @PathVariable UUID id,
        @RequestParam int fromVersion,
        @RequestParam int toVersion,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Workflow version comparison completed",
                workflowService.compareVersions(principal, id, fromVersion, toVersion)
            )
        );
    }

    @PostMapping("/{id}/versions/{versionNumber}/rollback")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Rollback to a previous workflow version by publishing its configuration as a new version (ADMIN only)")
    public ResponseEntity<ApiResponse<WorkflowResponse>> rollbackVersion(
        @PathVariable UUID id,
        @PathVariable int versionNumber,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Workflow rolled back and published as new version",
                workflowService.rollbackToVersion(principal, id, versionNumber)
            )
        );
    }

    @PostMapping("/from-template/{templateId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Instantiate an editable draft workflow from a predefined template (ADMIN only)")
    public ResponseEntity<ApiResponse<WorkflowResponse>> createFromTemplate(
        @PathVariable UUID templateId,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        WorkflowResponse created = templateService.createWorkflowFromTemplate(principal, templateId);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Draft workflow created from template", created));
    }
}
