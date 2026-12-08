package com.flowforge.analytics.service;

import com.flowforge.analytics.dto.AnalyticsFilter;
import com.flowforge.analytics.dto.BottleneckItemDto;
import com.flowforge.analytics.dto.WorkflowPerformanceDto;
import com.flowforge.analytics.dto.WorkflowRecommendationDto;
import com.flowforge.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Produces explainable, advisory workflow optimization recommendations strictly from
 * historical database metrics. Recommendations are always optional and user-controlled.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkflowRecommendationService {

    private final AnalyticsService analyticsService;

    public List<WorkflowRecommendationDto> generateRecommendations(CustomUserDetails principal, AnalyticsFilter filter) {
        List<WorkflowRecommendationDto> recommendations = new ArrayList<>();

        List<BottleneckItemDto> bottlenecks = analyticsService.getApprovalBottlenecks(principal, filter);
        for (BottleneckItemDto b : bottlenecks) {
            if (!b.lowSampleWarning() && (b.breachCount() > 0 || b.avgWaitingHours() >= 12.0)) {
                recommendations.add(new WorkflowRecommendationDto(
                    "rec-bottleneck-" + b.workflowId() + "-" + b.stepName().hashCode(),
                    "BOTTLENECK_RELIEF",
                    b.breachCount() > 0 ? "HIGH" : "MEDIUM",
                    b.workflowId(),
                    b.workflowName(),
                    "Add backup approver or escalation for \"" + b.stepName() + "\"",
                    "Historical data shows \"" + b.stepName() + "\" in \"" + b.workflowName() + "\" averages "
                        + b.avgWaitingHours() + " hrs wait time with " + b.breachCount() + " SLA breach(es).",
                    "Consider configuring an automatic escalation rule or switching this step to ANY_ONE with a secondary approver.",
                    true
                ));
                if (recommendations.size() >= 3) {
                    break;
                }
            }
        }

        List<WorkflowPerformanceDto> workflows = analyticsService.getWorkflowPerformance(principal, filter);
        for (WorkflowPerformanceDto wf : workflows) {
            if (wf.totalExecutions() >= 3 && wf.rejectionRate() >= 25.0) {
                recommendations.add(new WorkflowRecommendationDto(
                    "rec-rejection-" + wf.workflowId(),
                    "REJECTION_REVIEW",
                    "MEDIUM",
                    wf.workflowId(),
                    wf.workflowName(),
                    "Reduce rework on \"" + wf.workflowName() + "\" (" + wf.rejectionRate() + "% rejected)",
                    wf.totalExecutions() + " historical runs show a " + wf.rejectionRate()
                        + "% rejection rate, indicating missing upfront form guidance or validation.",
                    "Add clearer field placeholders/required validations in a new workflow version draft before publishing.",
                    true
                ));
            }
            if (wf.totalExecutions() >= 3 && wf.avgCompletionHours() >= 48.0) {
                recommendations.add(new WorkflowRecommendationDto(
                    "rec-sla-" + wf.workflowId(),
                    "SLA_OPTIMIZATION",
                    "LOW",
                    wf.workflowId(),
                    wf.workflowName(),
                    "Calibrate SLA targets for \"" + wf.workflowName() + "\"",
                    "Average end-to-end completion is " + wf.avgCompletionHours() + " hrs across "
                        + wf.totalExecutions() + " executions.",
                    "Review step-level SLA durations or run independent review steps in parallel to shorten cycle time.",
                    true
                ));
            }
        }

        if (recommendations.isEmpty()) {
            recommendations.add(new WorkflowRecommendationDto(
                "rec-healthy-baseline",
                "GENERAL_HEALTH",
                "INFO",
                null,
                null,
                "Workflows are operating within healthy baselines",
                "No recurring SLA bottlenecks or elevated rejection patterns were detected in the selected time window.",
                "Continue monitoring SLA compliance trends and publish workflow versions when process rules evolve.",
                true
            ));
        }

        return recommendations;
    }
}
