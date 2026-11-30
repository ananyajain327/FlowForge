package com.flowforge.request.controller;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.response.PageResponse;
import com.flowforge.request.RequestStatus;
import com.flowforge.request.dto.CancelRequestDto;
import com.flowforge.request.dto.CommentRequestDto;
import com.flowforge.request.dto.CommentResponseDto;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.request.dto.RequestDetailResponse;
import com.flowforge.request.dto.RequestStatsResponse;
import com.flowforge.request.dto.RequestSummaryResponse;
import com.flowforge.request.dto.UpdateRequestDto;
import com.flowforge.request.service.RequestService;
import com.flowforge.security.CustomUserDetails;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/requests")
@RequiredArgsConstructor
@Tag(name = "Requests", description = "Submit, draft, track, comment on, and cancel workflow requests")
public class RequestController {

    private final RequestService requestService;

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Create a new request (save as draft or submit immediately)")
    public ResponseEntity<ApiResponse<RequestDetailResponse>> createRequest(
        @Valid @RequestBody CreateRequestDto dto,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        RequestDetailResponse created = requestService.createRequest(principal, dto);
        String msg = dto.saveAsDraft() ? "Request draft saved successfully" : "Request submitted successfully";
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(msg, created));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "List requests with filtering, search, and pagination")
    public ResponseEntity<ApiResponse<PageResponse<RequestSummaryResponse>>> listRequests(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) RequestStatus status,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID requesterId,
        @RequestParam(required = false) Instant fromDate,
        @RequestParam(required = false) Instant toDate,
        @RequestParam(required = false) String search,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "createdAt") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir
    ) {
        PageResponse<RequestSummaryResponse> result = requestService.listRequests(
            principal, status, workflowId, departmentId, requesterId,
            fromDate, toDate, search, page, size, sortBy, sortDir
        );
        return ResponseEntity.ok(ApiResponse.ok("Requests fetched successfully", result));
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get aggregated request statistics for dashboard cards")
    public ResponseEntity<ApiResponse<RequestStatsResponse>> getStats(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(defaultValue = "false") boolean orgWide
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Request statistics fetched successfully", requestService.getStats(principal, orgWide))
        );
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get full request details including tasks, execution history, and comments")
    public ResponseEntity<ApiResponse<RequestDetailResponse>> getRequest(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Request fetched successfully", requestService.getRequestDetail(principal, id))
        );
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Update a DRAFT request")
    public ResponseEntity<ApiResponse<RequestDetailResponse>> updateDraft(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateRequestDto dto,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Draft updated successfully", requestService.updateDraft(principal, id, dto))
        );
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Delete a DRAFT request")
    public ResponseEntity<ApiResponse<Void>> deleteDraft(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        requestService.deleteDraft(principal, id);
        return ResponseEntity.ok(ApiResponse.ok("Draft deleted successfully", null));
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Submit a DRAFT request to start workflow execution")
    public ResponseEntity<ApiResponse<RequestDetailResponse>> submitDraft(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Request submitted successfully", requestService.submitDraft(principal, id))
        );
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Cancel a request and any active workflow execution/tasks")
    public ResponseEntity<ApiResponse<RequestDetailResponse>> cancelRequest(
        @PathVariable UUID id,
        @Valid @RequestBody(required = false) CancelRequestDto dto,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Request cancelled successfully", requestService.cancelRequest(principal, id, dto))
        );
    }

    @PostMapping("/{id}/comments")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Add a comment to a request")
    public ResponseEntity<ApiResponse<CommentResponseDto>> addComment(
        @PathVariable UUID id,
        @Valid @RequestBody CommentRequestDto dto,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Comment added successfully", requestService.addComment(principal, id, dto)));
    }

    @PutMapping("/{id}/comments/{commentId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Edit own comment on a request")
    public ResponseEntity<ApiResponse<CommentResponseDto>> updateComment(
        @PathVariable UUID id,
        @PathVariable UUID commentId,
        @Valid @RequestBody CommentRequestDto dto,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Comment updated successfully",
                requestService.updateComment(principal, id, commentId, dto))
        );
    }
}
