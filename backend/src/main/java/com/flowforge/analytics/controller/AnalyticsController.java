package com.flowforge.analytics.controller;

import com.flowforge.analytics.dto.AnalyticsFilter;
import com.flowforge.analytics.dto.AnalyticsInsightDto;
import com.flowforge.analytics.dto.ApprovalOverviewResponse;
import com.flowforge.analytics.dto.ApprovalTrendPointDto;
import com.flowforge.analytics.dto.BottleneckItemDto;
import com.flowforge.analytics.dto.DepartmentPerformanceDto;
import com.flowforge.analytics.dto.EscalationAnalyticsResponse;
import com.flowforge.analytics.dto.ExecutiveOverviewResponse;
import com.flowforge.analytics.dto.ProcessingTimeSummaryDto;
import com.flowforge.analytics.dto.RequestFunnelResponse;
import com.flowforge.analytics.dto.SlaAnalyticsOverviewResponse;
import com.flowforge.analytics.dto.SlaComplianceTrendPointDto;
import com.flowforge.analytics.dto.StagePerformanceDto;
import com.flowforge.analytics.dto.StatusDistributionItemDto;
import com.flowforge.analytics.dto.TimeSeriesPointDto;
import com.flowforge.analytics.dto.UserWorkloadDto;
import com.flowforge.analytics.dto.WorkflowPerformanceDto;
import com.flowforge.analytics.dto.WorkflowRecommendationDto;
import com.flowforge.analytics.dto.WorkloadDistributionResponse;
import com.flowforge.analytics.service.AnalyticsExportService;
import com.flowforge.analytics.service.AnalyticsInsightService;
import com.flowforge.analytics.service.AnalyticsService;
import com.flowforge.analytics.service.WorkflowRecommendationService;
import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.request.RequestStatus;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.sla.SlaStatus;
import com.flowforge.task.TaskPriority;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/analytics")
@RequiredArgsConstructor
public class AnalyticsController {

    private final AnalyticsService analyticsService;
    private final AnalyticsInsightService insightService;
    private final AnalyticsExportService exportService;
    private final WorkflowRecommendationService recommendationService;

    @GetMapping("/overview")
    public ResponseEntity<ApiResponse<ExecutiveOverviewResponse>> getOverview(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) RequestStatus requestStatus,
        @RequestParam(required = false) TaskPriority priority,
        @RequestParam(required = false) SlaStatus slaStatus,
        @RequestParam(required = false) UUID approverId,
        @RequestParam(required = false) UUID requesterId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, requestStatus, priority, slaStatus, approverId, requesterId, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Executive analytics overview retrieved",
            analyticsService.getExecutiveOverview(principal, filter)
        ));
    }

    @GetMapping("/requests/trends")
    public ResponseEntity<ApiResponse<List<TimeSeriesPointDto>>> getRequestTrends(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) RequestStatus requestStatus,
        @RequestParam(required = false) UUID requesterId,
        @RequestParam(defaultValue = "DAY") String groupBy
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, requestStatus, null, null, null, requesterId, groupBy, null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Request trends retrieved",
            analyticsService.getRequestTrends(principal, filter)
        ));
    }

    @GetMapping("/requests/status-distribution")
    public ResponseEntity<ApiResponse<List<StatusDistributionItemDto>>> getStatusDistribution(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) UUID requesterId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, requesterId, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Request status distribution retrieved",
            analyticsService.getRequestStatusDistribution(principal, filter)
        ));
    }

    @GetMapping("/requests/funnel")
    public ResponseEntity<ApiResponse<RequestFunnelResponse>> getRequestFunnel(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Request funnel retrieved",
            analyticsService.getRequestFunnel(principal, filter)
        ));
    }

    @GetMapping("/requests/processing-time")
    public ResponseEntity<ApiResponse<ProcessingTimeSummaryDto>> getProcessingTime(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Processing time summary retrieved",
            analyticsService.getProcessingTimeSummary(principal, filter)
        ));
    }

    @GetMapping("/approvals/overview")
    public ResponseEntity<ApiResponse<ApprovalOverviewResponse>> getApprovalOverview(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) TaskPriority priority,
        @RequestParam(required = false) UUID approverId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, priority, null, approverId, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Approval analytics overview retrieved",
            analyticsService.getApprovalOverview(principal, filter)
        ));
    }

    @GetMapping("/approvals/trends")
    public ResponseEntity<ApiResponse<List<ApprovalTrendPointDto>>> getApprovalTrends(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(defaultValue = "DAY") String groupBy
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, groupBy, null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Approval trends retrieved",
            analyticsService.getApprovalTrends(principal, filter)
        ));
    }

    @GetMapping("/approvals/bottlenecks")
    public ResponseEntity<ApiResponse<List<BottleneckItemDto>>> getApprovalBottlenecks(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Approval bottlenecks retrieved",
            analyticsService.getApprovalBottlenecks(principal, filter)
        ));
    }

    @GetMapping("/approvals/stage-performance")
    public ResponseEntity<ApiResponse<List<StagePerformanceDto>>> getStagePerformance(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Approval stage performance retrieved",
            analyticsService.getStagePerformance(principal, filter)
        ));
    }

    @GetMapping("/workflows/performance")
    public ResponseEntity<ApiResponse<List<WorkflowPerformanceDto>>> getWorkflowPerformance(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Workflow performance retrieved",
            analyticsService.getWorkflowPerformance(principal, filter)
        ));
    }

    @GetMapping("/workflows/comparison")
    public ResponseEntity<ApiResponse<List<WorkflowPerformanceDto>>> compareWorkflows(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) List<UUID> workflowIds
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, null, null, null, null, null, null, null, "DAY", workflowIds
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Workflow comparison retrieved",
            analyticsService.getWorkflowPerformance(principal, filter)
        ));
    }

    @GetMapping("/departments/performance")
    public ResponseEntity<ApiResponse<List<DepartmentPerformanceDto>>> getDepartmentPerformance(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Department performance retrieved",
            analyticsService.getDepartmentPerformance(principal, filter)
        ));
    }

    @GetMapping("/departments/comparison")
    public ResponseEntity<ApiResponse<List<DepartmentPerformanceDto>>> compareDepartments(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, null, null, null, null, null, null, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Department comparison retrieved",
            analyticsService.getDepartmentPerformance(principal, filter)
        ));
    }

    @GetMapping("/sla/overview")
    public ResponseEntity<ApiResponse<SlaAnalyticsOverviewResponse>> getSlaOverview(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) SlaStatus slaStatus,
        @RequestParam(required = false) TaskPriority priority
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, priority, slaStatus, null, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "SLA analytics overview retrieved",
            analyticsService.getSlaOverview(principal, filter)
        ));
    }

    @GetMapping("/sla/compliance-trends")
    public ResponseEntity<ApiResponse<List<SlaComplianceTrendPointDto>>> getSlaComplianceTrends(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(defaultValue = "DAY") String groupBy
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, groupBy, null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "SLA compliance trends retrieved",
            analyticsService.getSlaComplianceTrends(principal, filter)
        ));
    }

    @GetMapping("/sla/escalations")
    public ResponseEntity<ApiResponse<EscalationAnalyticsResponse>> getEscalationAnalytics(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(defaultValue = "DAY") String groupBy
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, groupBy, null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Escalation analytics retrieved",
            analyticsService.getEscalationAnalytics(principal, filter)
        ));
    }

    @GetMapping("/workload/distribution")
    public ResponseEntity<ApiResponse<WorkloadDistributionResponse>> getWorkloadDistribution(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) UUID approverId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, approverId, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Workload distribution retrieved",
            analyticsService.getWorkloadDistribution(principal, filter)
        ));
    }

    @GetMapping("/workload/users")
    public ResponseEntity<ApiResponse<List<UserWorkloadDto>>> getUserWorkloads(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "User workloads retrieved",
            analyticsService.getWorkloadDistribution(principal, filter).users()
        ));
    }

    @GetMapping("/workload/unassigned")
    public ResponseEntity<ApiResponse<Map<String, Long>>> getUnassignedWorkload(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, "DAY", null
        );
        WorkloadDistributionResponse wl = analyticsService.getWorkloadDistribution(principal, filter);
        return ResponseEntity.ok(ApiResponse.ok(
            "Unassigned workload summary retrieved",
            Map.of(
                "unassignedTasks", wl.unassignedTasks(),
                "roleQueueTasks", wl.roleQueueTasks()
            )
        ));
    }

    @GetMapping("/insights")
    public ResponseEntity<ApiResponse<List<AnalyticsInsightDto>>> getInsights(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Actionable analytics insights retrieved",
            insightService.generateInsights(principal, filter)
        ));
    }

    @GetMapping("/recommendations")
    public ResponseEntity<ApiResponse<List<WorkflowRecommendationDto>>> getRecommendations(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId
    ) {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, null, null, null, null, null, "DAY", null
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Smart workflow recommendations retrieved",
            recommendationService.generateRecommendations(principal, filter)
        ));
    }

    @GetMapping(value = "/export/{reportType}", produces = "text/csv")
    public void exportReport(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable String reportType,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) RequestStatus requestStatus,
        @RequestParam(required = false) TaskPriority priority,
        @RequestParam(required = false) SlaStatus slaStatus,
        @RequestParam(defaultValue = "DAY") String groupBy,
        HttpServletResponse response
    ) throws IOException {
        AnalyticsFilter filter = AnalyticsFilter.normalize(
            startDate, endDate, departmentId, workflowId, requestStatus, priority, slaStatus, null, null, groupBy, null
        );
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader(
            HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=\"flowforge-analytics-" + reportType.replaceAll("[^a-zA-Z0-9_-]", "") + ".csv\""
        );
        try (BufferedWriter writer = new BufferedWriter(
            new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8)
        )) {
            exportService.streamCsv(writer, reportType, principal, filter);
        }
    }
}
