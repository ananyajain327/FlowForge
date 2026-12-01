package com.flowforge.analytics.dto;

import java.util.UUID;

public record WorkflowPerformanceDto(
    UUID workflowId,
    String workflowName,
    String workflowCode,
    String status,
    long totalExecutions,
    long completedExecutions,
    long rejectedExecutions,
    long runningExecutions,
    long failedExecutions,
    double avgCompletionHours,
    double slaComplianceRate,
    double rejectionRate,
    double completionRate,
    double avgApprovalStages,
    long pendingWorkload
) {
}
