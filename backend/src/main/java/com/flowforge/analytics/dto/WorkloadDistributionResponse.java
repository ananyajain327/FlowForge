package com.flowforge.analytics.dto;

import java.util.List;

public record WorkloadDistributionResponse(
    List<UserWorkloadDto> users,
    long unassignedTasks,
    long roleQueueTasks,
    long overloadedCount,
    long lowLoadCount
) {
}
