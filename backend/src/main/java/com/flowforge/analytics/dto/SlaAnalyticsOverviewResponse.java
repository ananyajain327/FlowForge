package com.flowforge.analytics.dto;

import java.util.List;

public record SlaAnalyticsOverviewResponse(
    long totalRecords,
    long activeCount,
    long warningCount,
    long overdueCount,
    long pausedCount,
    long completedCount,
    long cancelledCount,
    long completedWithinSla,
    long breachedCount,
    double complianceRate,
    double avgCompletionHours,
    double avgOverdueHours,
    long totalEscalations,
    List<StatusDistributionItemDto> statusDistribution
) {
}
