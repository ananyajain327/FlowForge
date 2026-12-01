package com.flowforge.analytics.dto;

public record ProcessingTimeSummaryDto(
    double avgCompletionHours,
    double medianCompletionHours,
    double avgApprovalHours,
    long sampleCount
) {
}
