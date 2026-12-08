package com.flowforge.task.controller;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.response.PageResponse;
import com.flowforge.request.dto.ActivityResponseDto;
import com.flowforge.request.dto.CommentRequestDto;
import com.flowforge.request.dto.CommentResponseDto;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.task.TaskPriority;
import com.flowforge.task.TaskStatus;
import com.flowforge.task.dto.AssignTaskRequest;
import com.flowforge.task.dto.TaskDetailResponse;
import com.flowforge.task.dto.TaskDelegationCandidateResponse;
import com.flowforge.task.dto.TaskStatsResponse;
import com.flowforge.task.dto.TaskSummaryResponse;
import com.flowforge.task.dto.UpdateTaskStatusRequest;
import com.flowforge.task.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/tasks")
@RequiredArgsConstructor
@Tag(name = "Tasks", description = "Task inbox, assignment, claiming, status tracking, and comments")
public class TaskController {

    private final TaskService taskService;

    @GetMapping("/my-inbox")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get current user's task inbox (assigned + eligible unassigned role tasks)")
    public ResponseEntity<ApiResponse<PageResponse<TaskSummaryResponse>>> getMyInbox(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) String mode,
        @RequestParam(required = false) TaskStatus status,
        @RequestParam(required = false) TaskPriority priority,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(defaultValue = "false") boolean overdueOnly,
        @RequestParam(required = false) Instant fromDate,
        @RequestParam(required = false) Instant toDate,
        @RequestParam(required = false) String search,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "createdAt") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Task inbox fetched successfully",
            taskService.getMyInbox(
                principal, mode, status, priority, workflowId, departmentId,
                overdueOnly, fromDate, toDate, search, page, size, sortBy, sortDir
            )
        ));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "List tasks (ADMIN/MANAGER see organization scope; others see eligible tasks)")
    public ResponseEntity<ApiResponse<PageResponse<TaskSummaryResponse>>> listTasks(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) TaskStatus status,
        @RequestParam(required = false) TaskPriority priority,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(defaultValue = "false") boolean overdueOnly,
        @RequestParam(required = false) Instant fromDate,
        @RequestParam(required = false) Instant toDate,
        @RequestParam(required = false) String search,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "createdAt") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Tasks fetched successfully",
            taskService.listTasks(
                principal, status, priority, workflowId, departmentId,
                overdueOnly, fromDate, toDate, search, page, size, sortBy, sortDir
            )
        ));
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get aggregated task statistics for inbox and dashboards")
    public ResponseEntity<ApiResponse<TaskStatsResponse>> getStats(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Task statistics fetched successfully", taskService.getTaskStats(principal))
        );
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get full task details including linked request form data and history")
    public ResponseEntity<ApiResponse<TaskDetailResponse>> getTask(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Task fetched successfully", taskService.getTask(principal, id))
        );
    }

    @PatchMapping("/{id}/assign")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Claim, assign/reassign, or release a task")
    public ResponseEntity<ApiResponse<TaskDetailResponse>> assignTask(
        @PathVariable UUID id,
        @Valid @RequestBody AssignTaskRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Task assignment updated successfully", taskService.assignTask(principal, id, request))
        );
    }

    @GetMapping("/{id}/delegation-candidates")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "List safe eligible delegation targets for an actionable approval task")
    public ResponseEntity<ApiResponse<List<TaskDelegationCandidateResponse>>> listDelegationCandidates(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Delegation candidates fetched successfully", taskService.listDelegationCandidates(principal, id))
        );
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Update task status (PENDING / IN_PROGRESS)")
    public ResponseEntity<ApiResponse<TaskDetailResponse>> updateStatus(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateTaskStatusRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Task status updated successfully", taskService.updateTaskStatus(principal, id, request))
        );
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get task activity history")
    public ResponseEntity<ApiResponse<List<ActivityResponseDto>>> getHistory(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Task history fetched successfully", taskService.getTaskHistory(principal, id))
        );
    }

    @PostMapping("/{id}/comments")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Add a comment to a task")
    public ResponseEntity<ApiResponse<CommentResponseDto>> addComment(
        @PathVariable UUID id,
        @Valid @RequestBody CommentRequestDto dto,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Comment added successfully", taskService.addComment(principal, id, dto)));
    }

    @PutMapping("/{id}/comments/{commentId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Edit own comment on a task")
    public ResponseEntity<ApiResponse<CommentResponseDto>> updateComment(
        @PathVariable UUID id,
        @PathVariable UUID commentId,
        @Valid @RequestBody CommentRequestDto dto,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Comment updated successfully",
                taskService.updateComment(principal, id, commentId, dto))
        );
    }
}


