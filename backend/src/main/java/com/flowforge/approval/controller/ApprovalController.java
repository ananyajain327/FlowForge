package com.flowforge.approval.controller;

import com.flowforge.approval.dto.ApprovalRecordDto;
import com.flowforge.approval.dto.ApproveTaskRequest;
import com.flowforge.approval.dto.DelegateTaskRequest;
import com.flowforge.approval.dto.RejectTaskRequest;
import com.flowforge.approval.dto.RequestInfoRequest;
import com.flowforge.approval.dto.RequestRevisionDto;
import com.flowforge.approval.dto.ResubmitRequestDto;
import com.flowforge.approval.dto.SendBackRequest;
import com.flowforge.approval.dto.TaskApprovalDetailsResponse;
import com.flowforge.approval.service.ApprovalService;
import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.request.dto.RequestDetailResponse;
import com.flowforge.request.service.RequestService;
import com.flowforge.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX)
@RequiredArgsConstructor
@Tag(name = "Approvals", description = "Approval decisions, policies, delegation, send-back, and resubmission")
public class ApprovalController {

    private final ApprovalService approvalService;
    private final RequestService requestService;

    @PostMapping("/tasks/{taskId}/approve")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Approve an actionable task and evaluate step approval policy")
    public ResponseEntity<ApiResponse<TaskApprovalDetailsResponse>> approveTask(
        @PathVariable UUID taskId,
        @Valid @RequestBody(required = false) ApproveTaskRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Task approved successfully",
            approvalService.approveTask(principal, taskId, request)
        ));
    }

    @PostMapping("/tasks/{taskId}/reject")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Reject a task and terminate/route the workflow request")
    public ResponseEntity<ApiResponse<TaskApprovalDetailsResponse>> rejectTask(
        @PathVariable UUID taskId,
        @Valid @RequestBody RejectTaskRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Task rejected successfully",
            approvalService.rejectTask(principal, taskId, request)
        ));
    }

    @PostMapping("/tasks/{taskId}/send-back")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Send a request back to the requester for corrections")
    public ResponseEntity<ApiResponse<TaskApprovalDetailsResponse>> sendBackTask(
        @PathVariable UUID taskId,
        @Valid @RequestBody SendBackRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Request sent back for changes",
            approvalService.sendBackTask(principal, taskId, request)
        ));
    }

    @PostMapping("/tasks/{taskId}/delegate")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Delegate an approval task to another eligible active user")
    public ResponseEntity<ApiResponse<TaskApprovalDetailsResponse>> delegateTask(
        @PathVariable UUID taskId,
        @Valid @RequestBody DelegateTaskRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Task delegated successfully",
            approvalService.delegateTask(principal, taskId, request)
        ));
    }

    @PostMapping("/tasks/{taskId}/request-information")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Request additional information from the requester")
    public ResponseEntity<ApiResponse<TaskApprovalDetailsResponse>> requestInformation(
        @PathVariable UUID taskId,
        @Valid @RequestBody RequestInfoRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Information requested from requester",
            approvalService.requestInformation(principal, taskId, request)
        ));
    }

    @PostMapping("/requests/{requestId}/resubmit")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Resubmit a request after CHANGES_REQUESTED or INFORMATION_REQUESTED")
    public ResponseEntity<ApiResponse<RequestDetailResponse>> resubmitRequest(
        @PathVariable UUID requestId,
        @Valid @RequestBody(required = false) ResubmitRequestDto request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        approvalService.resubmitRequest(principal, requestId, request);
        return ResponseEntity.ok(ApiResponse.ok(
            "Request resubmitted successfully",
            requestService.getRequestDetail(principal, requestId)
        ));
    }

    @GetMapping("/requests/{requestId}/approval-history")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get immutable approval decision history for a request")
    public ResponseEntity<ApiResponse<List<ApprovalRecordDto>>> getApprovalHistory(
        @PathVariable UUID requestId,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Approval history fetched successfully",
            approvalService.getRequestApprovalHistory(principal, requestId)
        ));
    }

    @GetMapping("/requests/{requestId}/revisions")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get form submission revision history for a request")
    public ResponseEntity<ApiResponse<List<RequestRevisionDto>>> getRevisions(
        @PathVariable UUID requestId,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Request revisions fetched successfully",
            approvalService.getRequestRevisions(principal, requestId)
        ));
    }

    @GetMapping("/tasks/{taskId}/approval-details")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get approval policy status, decisions, and delegations for a task")
    public ResponseEntity<ApiResponse<TaskApprovalDetailsResponse>> getTaskApprovalDetails(
        @PathVariable UUID taskId,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Task approval details fetched successfully",
            approvalService.getTaskApprovalDetails(principal, taskId)
        ));
    }
}
