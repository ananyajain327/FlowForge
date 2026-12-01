package com.flowforge.notification.dto;

public record EmailDeliverySummaryResponse(
    boolean mailEnabled,
    long pendingCount,
    long processingCount,
    long retryingCount,
    long sentCount,
    long failedCount
) {
}
