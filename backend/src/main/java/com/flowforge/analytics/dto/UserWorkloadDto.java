package com.flowforge.analytics.dto;

import java.util.UUID;

public record UserWorkloadDto(
    UUID userId,
    String fullName,
    String departmentName,
    long assignedCount,
    long completedCount,
    long pendingCount,
    long overdueCount,
    double avgProcessingHours,
    double slaComplianceRate,
    String workloadStatus
) {
}
