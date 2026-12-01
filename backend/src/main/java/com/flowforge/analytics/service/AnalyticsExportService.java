package com.flowforge.analytics.service;

import com.flowforge.analytics.dto.AnalyticsFilter;
import com.flowforge.analytics.dto.BottleneckItemDto;
import com.flowforge.analytics.dto.DepartmentPerformanceDto;
import com.flowforge.analytics.dto.SlaAnalyticsOverviewResponse;
import com.flowforge.analytics.dto.TimeSeriesPointDto;
import com.flowforge.analytics.dto.UserWorkloadDto;
import com.flowforge.analytics.dto.WorkflowPerformanceDto;
import com.flowforge.analytics.dto.WorkloadDistributionResponse;
import com.flowforge.audit.service.AuditService;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.Writer;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AnalyticsExportService {

    private final AnalyticsService analyticsService;

    public void streamCsv(
        Writer writer,
        String reportType,
        CustomUserDetails principal,
        AnalyticsFilter filter
    ) throws IOException {
        String normalized = reportType == null ? "" : reportType.trim().toLowerCase(Locale.ROOT);

        // Metadata header rows (timestamp + applied filter criteria)
        writer.write(cell("Report Type") + "," + cell(normalized.toUpperCase(Locale.ROOT)) + "\n");
        writer.write(cell("Generated At (UTC)") + "," + cell(Instant.now().toString()) + "\n");
        writer.write(cell("Date Range (UTC)") + "," + cell(filter.startDate() + " to " + filter.endDate()) + "\n");
        writer.write(cell("Group By") + "," + cell(filter.groupBy()) + "\n");
        writer.write("\n");

        switch (normalized) {
            case "requests" -> writeRequestsReport(writer, principal, filter);
            case "workflows" -> writeWorkflowsReport(writer, principal, filter);
            case "departments" -> writeDepartmentsReport(writer, principal, filter);
            case "sla" -> writeSlaReport(writer, principal, filter);
            case "bottlenecks" -> writeBottlenecksReport(writer, principal, filter);
            case "workload" -> writeWorkloadReport(writer, principal, filter);
            default -> throw new BadRequestException(
                "Unsupported reportType '" + reportType + "'. Allowed: requests, workflows, departments, sla, bottlenecks, workload"
            );
        }
        writer.flush();
    }

    private void writeRequestsReport(Writer writer, CustomUserDetails principal, AnalyticsFilter filter) throws IOException {
        List<TimeSeriesPointDto> rows = analyticsService.getRequestTrends(principal, filter);
        writer.write("Bucket,Submitted,Completed,Rejected,Cancelled\n");
        for (TimeSeriesPointDto r : rows) {
            writer.write(String.join(",",
                cell(r.bucket()),
                cell(r.submitted()),
                cell(r.completed()),
                cell(r.rejected()),
                cell(r.cancelled())
            ) + "\n");
        }
    }

    private void writeWorkflowsReport(Writer writer, CustomUserDetails principal, AnalyticsFilter filter) throws IOException {
        List<WorkflowPerformanceDto> rows = analyticsService.getWorkflowPerformance(principal, filter);
        writer.write("Workflow Name,Code,Status,Total Executions,Completed,Rejected,Running,Failed,Avg Completion Hours,SLA Compliance %,Rejection Rate %,Completion Rate %\n");
        for (WorkflowPerformanceDto r : rows) {
            writer.write(String.join(",",
                cell(r.workflowName()),
                cell(r.workflowCode()),
                cell(r.status()),
                cell(r.totalExecutions()),
                cell(r.completedExecutions()),
                cell(r.rejectedExecutions()),
                cell(r.runningExecutions()),
                cell(r.failedExecutions()),
                cell(r.avgCompletionHours()),
                cell(r.slaComplianceRate()),
                cell(r.rejectionRate()),
                cell(r.completionRate())
            ) + "\n");
        }
    }

    private void writeDepartmentsReport(Writer writer, CustomUserDetails principal, AnalyticsFilter filter) throws IOException {
        List<DepartmentPerformanceDto> rows = analyticsService.getDepartmentPerformance(principal, filter);
        writer.write("Department,Total Requests,Awaiting Approval,Completed,Rejected,Avg Processing Hours,Avg Approval Hours,SLA Compliance %,SLA Breaches,Sample Size\n");
        for (DepartmentPerformanceDto r : rows) {
            writer.write(String.join(",",
                cell(r.departmentName()),
                cell(r.totalRequests()),
                cell(r.awaitingApproval()),
                cell(r.completedRequests()),
                cell(r.rejectedRequests()),
                cell(r.avgProcessingHours()),
                cell(r.avgApprovalHours()),
                cell(r.slaComplianceRate()),
                cell(r.slaBreaches()),
                cell(r.sampleSize())
            ) + "\n");
        }
    }

    private void writeSlaReport(Writer writer, CustomUserDetails principal, AnalyticsFilter filter) throws IOException {
        SlaAnalyticsOverviewResponse s = analyticsService.getSlaOverview(principal, filter);
        writer.write("Metric,Value\n");
        writer.write(cell("Total SLA Records") + "," + cell(s.totalRecords()) + "\n");
        writer.write(cell("Active") + "," + cell(s.activeCount()) + "\n");
        writer.write(cell("Warning") + "," + cell(s.warningCount()) + "\n");
        writer.write(cell("Overdue") + "," + cell(s.overdueCount()) + "\n");
        writer.write(cell("Paused") + "," + cell(s.pausedCount()) + "\n");
        writer.write(cell("Completed Within SLA") + "," + cell(s.completedWithinSla()) + "\n");
        writer.write(cell("Breached") + "," + cell(s.breachedCount()) + "\n");
        writer.write(cell("Compliance Rate %") + "," + cell(s.complianceRate()) + "\n");
        writer.write(cell("Avg Completion Hours") + "," + cell(s.avgCompletionHours()) + "\n");
        writer.write(cell("Avg Overdue Hours") + "," + cell(s.avgOverdueHours()) + "\n");
        writer.write(cell("Total Escalations") + "," + cell(s.totalEscalations()) + "\n");
    }

    private void writeBottlenecksReport(Writer writer, CustomUserDetails principal, AnalyticsFilter filter) throws IOException {
        List<BottleneckItemDto> rows = analyticsService.getApprovalBottlenecks(principal, filter);
        writer.write("Workflow,Step,Department,Avg Waiting Hours,Pending Count,SLA Breaches,Sample Size,Low Sample Warning\n");
        for (BottleneckItemDto r : rows) {
            writer.write(String.join(",",
                cell(r.workflowName()),
                cell(r.stepName()),
                cell(r.departmentName()),
                cell(r.avgWaitingHours()),
                cell(r.pendingCount()),
                cell(r.breachCount()),
                cell(r.sampleSize()),
                cell(r.lowSampleWarning())
            ) + "\n");
        }
    }

    private void writeWorkloadReport(Writer writer, CustomUserDetails principal, AnalyticsFilter filter) throws IOException {
        WorkloadDistributionResponse wl = analyticsService.getWorkloadDistribution(principal, filter);
        writer.write("User,Department,Assigned,Completed,Pending,Overdue,Avg Processing Hours,SLA Compliance %,Workload Status\n");
        for (UserWorkloadDto u : wl.users()) {
            writer.write(String.join(",",
                cell(u.fullName()),
                cell(u.departmentName()),
                cell(u.assignedCount()),
                cell(u.completedCount()),
                cell(u.pendingCount()),
                cell(u.overdueCount()),
                cell(u.avgProcessingHours()),
                cell(u.slaComplianceRate()),
                cell(u.workloadStatus())
            ) + "\n");
        }
    }

    private String cell(Object value) {
        return AuditService.csvCell(value == null ? "" : value.toString());
    }
}
