package com.flowforge.request.dto;

import java.util.Map;

public record RequestStatsResponse(
    long totalRequests,
    long draftRequests,
    long pendingRequests,
    long completedRequests,
    long rejectedRequests,
    long cancelledRequests,
    Map<String, Long> statusBreakdown
) {}
