package com.flowforge.analytics.dto;

import java.util.UUID;

public record StagePerformanceDto(
    UUID workflowId,
    String workflowName,
    UUID stepId,
    String stepName,
    double avgHours,
    long decisionCount,
    double rejectionRate
) {
}
