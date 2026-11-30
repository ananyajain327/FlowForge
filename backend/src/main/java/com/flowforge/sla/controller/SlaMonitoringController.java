package com.flowforge.sla.controller;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.response.PageResponse;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.sla.SlaStatus;
import com.flowforge.sla.dto.EscalationResponse;
import com.flowforge.sla.dto.SlaDashboardResponse;
import com.flowforge.sla.dto.SlaEventResponse;
import com.flowforge.sla.dto.SlaTrackingResponse;
import com.flowforge.sla.service.SlaMonitoringService;
import com.flowforge.task.TaskPriority;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/sla")
@RequiredArgsConstructor
@Tag(name = "SLA Monitoring", description = "Live SLA dashboard analytics, active/warning/overdue lists, and task SLA history")
public class SlaMonitoringController {

    private final SlaMonitoringService monitoringService;

    @GetMapping("/dashboard")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "Get aggregated SLA compliance and performance analytics")
    public ResponseEntity<ApiResponse<SlaDashboardResponse>> getDashboard(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("SLA dashboard fetched successfully", monitoringService.getDashboard(principal))
        );
    }

    @GetMapping("/active")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "List active SLAs (ACTIVE, WARNING, OVERDUE)")
    public ResponseEntity<ApiResponse<PageResponse<SlaTrackingResponse>>> listActive(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) TaskPriority priority,
        @RequestParam(required = false) Integer minEscalationLevel,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "dueAt") String sortBy,
        @RequestParam(defaultValue = "asc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Active SLAs fetched successfully",
            monitoringService.listByStatuses(
                principal, List.of(SlaStatus.ACTIVE, SlaStatus.WARNING, SlaStatus.OVERDUE),
                workflowId, departmentId, priority, minEscalationLevel, page, size, sortBy, sortDir
            )
        ));
    }

    @GetMapping("/overdue")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "List overdue SLA tasks")
    public ResponseEntity<ApiResponse<PageResponse<SlaTrackingResponse>>> listOverdue(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) TaskPriority priority,
        @RequestParam(required = false) Integer minEscalationLevel,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "dueAt") String sortBy,
        @RequestParam(defaultValue = "asc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Overdue SLAs fetched successfully",
            monitoringService.listByStatuses(
                principal, List.of(SlaStatus.OVERDUE),
                workflowId, departmentId, priority, minEscalationLevel, page, size, sortBy, sortDir
            )
        ));
    }

    @GetMapping("/warnings")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "List SLA tasks approaching deadline (WARNING)")
    public ResponseEntity<ApiResponse<PageResponse<SlaTrackingResponse>>> listWarnings(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) TaskPriority priority,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "dueAt") String sortBy,
        @RequestParam(defaultValue = "asc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Warning SLAs fetched successfully",
            monitoringService.listByStatuses(
                principal, List.of(SlaStatus.WARNING),
                workflowId, departmentId, priority, null, page, size, sortBy, sortDir
            )
        ));
    }

    @GetMapping("/tasks/{taskId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get SLA status and timing for a specific task")
    public ResponseEntity<ApiResponse<SlaTrackingResponse>> getTaskSla(
        @PathVariable UUID taskId,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Task SLA fetched successfully", monitoringService.getTaskSla(principal, taskId))
        );
    }

    @GetMapping("/tasks/{taskId}/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get SLA event history for a specific task")
    public ResponseEntity<ApiResponse<List<SlaEventResponse>>> getTaskSlaHistory(
        @PathVariable UUID taskId,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Task SLA history fetched successfully", monitoringService.getTaskSlaHistory(principal, taskId))
        );
    }

    @GetMapping("/tasks/{taskId}/escalations")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Get escalation history for a specific task")
    public ResponseEntity<ApiResponse<List<EscalationResponse>>> getTaskEscalations(
        @PathVariable UUID taskId,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Task escalations fetched successfully", monitoringService.getTaskEscalations(principal, taskId))
        );
    }
}
