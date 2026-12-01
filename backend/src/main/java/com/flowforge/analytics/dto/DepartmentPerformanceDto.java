package com.flowforge.analytics.dto;

import java.util.UUID;

public record DepartmentPerformanceDto(
    UUID departmentId,
    String departmentName,
    long totalRequests,
    long awaitingApproval,
    long completedRequests,
    long rejectedRequests,
    double avgProcessingHours,
    double avgApprovalHours,
    double slaComplianceRate,
    long slaBreaches,
    long currentWorkload,
    long sampleSize
) {
}
