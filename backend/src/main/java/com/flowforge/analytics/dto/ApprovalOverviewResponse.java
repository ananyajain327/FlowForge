package com.flowforge.analytics.dto;

public record ApprovalOverviewResponse(
    long totalProcessed,
    long approvedCount,
    long rejectedCount,
    long sentBackCount,
    long delegatedCount,
    long infoRequestedCount,
    double approvalRate,
    double rejectionRate,
    double avgApprovalHours,
    double medianApprovalHours,
    long pendingCount,
    double longestPendingHours
) {
}
