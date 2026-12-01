package com.flowforge.analytics.service;

import com.flowforge.analytics.dto.AnalyticsFilter;
import com.flowforge.analytics.dto.AnalyticsInsightDto;
import com.flowforge.analytics.dto.BottleneckItemDto;
import com.flowforge.analytics.dto.DepartmentPerformanceDto;
import com.flowforge.analytics.dto.ExecutiveOverviewResponse;
import com.flowforge.analytics.dto.KpiMetricDto;
import com.flowforge.analytics.dto.SlaAnalyticsOverviewResponse;
import com.flowforge.analytics.dto.WorkflowPerformanceDto;
import com.flowforge.analytics.dto.WorkloadDistributionResponse;
import com.flowforge.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Generates deterministic, rule-based operational insights strictly from real
 * database metrics (no AI or fabricated observations).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AnalyticsInsightService {

    private final AnalyticsService analyticsService;
    private final AnalyticsScopeResolver scopeResolver;

    public List<AnalyticsInsightDto> generateInsights(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<AnalyticsInsightDto> insights = new ArrayList<>();

        ExecutiveOverviewResponse overview = analyticsService.getExecutiveOverview(principal, filter);
        SlaAnalyticsOverviewResponse sla = analyticsService.getSlaOverview(principal, filter);

        if (sla.overdueCount() > 0 || sla.breachedCount() > 0) {
            insights.add(new AnalyticsInsightDto(
                "sla-breaches",
                "CRITICAL",
                "SLA",
                sla.breachedCount() + " SLA breach(es) detected in selected period",
                "There are currently " + sla.overdueCount() + " overdue SLA task(s) and "
                    + sla.breachedCount() + " total breached record(s). Review the SLA Monitor to prevent further escalations.",
                "SLA Breaches",
                String.valueOf(sla.breachedCount())
            ));
        }

        overview.kpis().stream()
            .filter(k -> "slaComplianceRate".equals(k.key()) && k.changePercent() != null && k.changePercent() < -5.0)
            .findFirst()
            .ifPresent(k -> insights.add(new AnalyticsInsightDto(
                "sla-compliance-drop",
                "WARNING",
                "SLA",
                "SLA compliance dropped by " + Math.abs(k.changePercent()) + "% vs previous period",
                "Current SLA compliance is " + k.value() + "% compared with " + k.previousValue() + "% in the previous equivalent window.",
                "SLA Compliance",
                k.value() + "%"
            )));

        overview.kpis().stream()
            .filter(k -> "avgCompletionHours".equals(k.key()) && k.changePercent() != null && k.changePercent() <= -10.0)
            .findFirst()
            .ifPresent(k -> insights.add(new AnalyticsInsightDto(
                "completion-speedup",
                "POSITIVE",
                "EFFICIENCY",
                "Average completion time improved by " + Math.abs(k.changePercent()) + "%",
                "Requests are completing in " + k.value() + " hrs on average (previously " + k.previousValue() + " hrs).",
                "Avg Completion",
                k.value() + " hrs"
            )));

        List<BottleneckItemDto> bottlenecks = analyticsService.getApprovalBottlenecks(principal, filter);
        bottlenecks.stream()
            .filter(b -> !b.lowSampleWarning() && (b.breachCount() > 0 || b.pendingCount() >= 3 || b.avgWaitingHours() >= 12.0))
            .findFirst()
            .ifPresent(b -> insights.add(new AnalyticsInsightDto(
                "top-bottleneck",
                "WARNING",
                "APPROVAL",
                "Primary approval delay at \"" + b.stepName() + "\" (" + b.workflowName() + ")",
                "Step averages " + b.avgWaitingHours() + " hrs wait time with " + b.pendingCount()
                    + " pending task(s) and " + b.breachCount() + " SLA breach(es) across " + b.sampleSize() + " samples.",
                "Avg Wait Time",
                b.avgWaitingHours() + " hrs"
            )));

        List<WorkflowPerformanceDto> workflows = analyticsService.getWorkflowPerformance(principal, filter);
        workflows.stream()
            .filter(w -> w.totalExecutions() >= 3 && w.rejectionRate() >= 30.0)
            .findFirst()
            .ifPresent(w -> insights.add(new AnalyticsInsightDto(
                "high-rejection-wf",
                "INFO",
                "WORKFLOW",
                "Elevated rejection rate in \"" + w.workflowName() + "\" (" + w.rejectionRate() + "%)",
                w.rejectedExecutions() + " of " + w.totalExecutions()
                    + " executions were rejected. Consider clarifying form guidance or validation rules.",
                "Rejection Rate",
                w.rejectionRate() + "%"
            )));

        if (scope.admin() || scope.manager()) {
            WorkloadDistributionResponse workload = analyticsService.getWorkloadDistribution(principal, filter);
            if (workload.unassignedTasks() > 0) {
                insights.add(new AnalyticsInsightDto(
                    "unassigned-tasks",
                    workload.unassignedTasks() >= 5 ? "WARNING" : "INFO",
                    "WORKLOAD",
                    workload.unassignedTasks() + " open task(s) are currently unassigned",
                    workload.roleQueueTasks() + " of these are waiting in role queues for a team member to claim.",
                    "Unassigned Tasks",
                    String.valueOf(workload.unassignedTasks())
                ));
            }

            List<DepartmentPerformanceDto> depts = analyticsService.getDepartmentPerformance(principal, filter);
            depts.stream()
                .filter(d -> d.currentWorkload() > 0)
                .findFirst()
                .ifPresent(d -> insights.add(new AnalyticsInsightDto(
                    "dept-workload",
                    "INFO",
                    "DEPARTMENT",
                    "Highest active workload in " + d.departmentName(),
                    d.departmentName() + " accounts for " + d.awaitingApproval()
                        + " pending request(s) across " + d.totalRequests() + " total requests.",
                    "Pending Requests",
                    String.valueOf(d.awaitingApproval())
                )));
        }

        return insights;
    }
}
