package com.flowforge.workflowengine.controller;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.response.PageResponse;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.workflowengine.InstanceStatus;
import com.flowforge.workflowengine.dto.CancelInstanceRequest;
import com.flowforge.workflowengine.dto.CurrentStepResponse;
import com.flowforge.workflowengine.dto.ExecutionEventResponse;
import com.flowforge.workflowengine.dto.StartWorkflowRequest;
import com.flowforge.workflowengine.dto.WorkflowInstanceResponse;
import com.flowforge.workflowengine.dto.WorkflowInstanceSummary;
import com.flowforge.workflowengine.service.WorkflowExecutionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping(AppConstants.API_V1_PREFIX)
@RequiredArgsConstructor
@Tag(name = "Workflow Execution", description = "Start, track, inspect, and cancel workflow instances")
public class WorkflowInstanceController {

    private final WorkflowExecutionService executionService;

    @PostMapping("/workflow-instances")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Start a published workflow instance")
    public ResponseEntity<ApiResponse<WorkflowInstanceResponse>> startWorkflow(
        @Valid @RequestBody StartWorkflowRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        WorkflowInstanceResponse response = executionService.startWorkflow(principal, request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Workflow instance started successfully", response));
    }

    @GetMapping("/workflow-instances")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "List workflow instances in the user's organization")
    public ResponseEntity<ApiResponse<PageResponse<WorkflowInstanceSummary>>> listInstances(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) InstanceStatus status,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) UUID initiatedBy,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "startedAt") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir
    ) {
        PageResponse<WorkflowInstanceSummary> result = executionService.listInstances(
            principal, status, workflowId, initiatedBy, page, size, sortBy, sortDir
        );
        return ResponseEntity.ok(ApiResponse.ok("Workflow instances fetched successfully", result));
    }

    @GetMapping("/workflow-instances/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get workflow instance details")
    public ResponseEntity<ApiResponse<WorkflowInstanceResponse>> getInstance(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Workflow instance fetched successfully", executionService.getInstance(principal, id))
        );
    }

    @GetMapping("/workflow-instances/{id}/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get chronological execution event history for a workflow instance")
    public ResponseEntity<ApiResponse<List<ExecutionEventResponse>>> getHistory(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Execution history fetched successfully", executionService.getHistory(principal, id))
        );
    }

    @GetMapping("/workflow-instances/{id}/current-step")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get current execution step details for a workflow instance")
    public ResponseEntity<ApiResponse<CurrentStepResponse>> getCurrentStep(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Current step fetched successfully", executionService.getCurrentStep(principal, id))
        );
    }

    @PostMapping("/workflow-instances/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Cancel a RUNNING or WAITING_FOR_APPROVAL workflow instance")
    public ResponseEntity<ApiResponse<WorkflowInstanceResponse>> cancelInstance(
        @PathVariable UUID id,
        @Valid @RequestBody(required = false) CancelInstanceRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Workflow instance cancelled successfully",
                executionService.cancelWorkflow(principal, id, request))
        );
    }

    @GetMapping("/workflows/{workflowId}/instances")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "List all instances for a specific workflow (ADMIN/MANAGER)")
    public ResponseEntity<ApiResponse<PageResponse<WorkflowInstanceSummary>>> listWorkflowInstances(
        @PathVariable UUID workflowId,
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) InstanceStatus status,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "startedAt") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir
    ) {
        PageResponse<WorkflowInstanceSummary> result = executionService.listInstances(
            principal, status, workflowId, null, page, size, sortBy, sortDir
        );
        return ResponseEntity.ok(ApiResponse.ok("Workflow instances fetched successfully", result));
    }
}
