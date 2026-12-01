package com.flowforge.analytics.dto;

import java.util.UUID;

public record BottleneckItemDto(
    UUID workflowId,
    String workflowName,
    UUID stepId,
    String stepName,
    String departmentName,
    double avgWaitingHours,
    long pendingCount,
    long breachCount,
    long sampleSize,
    boolean lowSampleWarning
) {
}
