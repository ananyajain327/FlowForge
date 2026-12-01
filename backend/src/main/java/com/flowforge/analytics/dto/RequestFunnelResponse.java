package com.flowforge.analytics.dto;

import java.util.List;

public record RequestFunnelResponse(
    List<FunnelStageDto> stages,
    double overallCompletionRate,
    double rejectionRate,
    long totalSubmitted
) {
}
