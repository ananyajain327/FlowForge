package com.flowforge.analytics.dto;

public record FunnelStageDto(
    String stage,
    long count,
    double conversionPercent,
    double avgHoursInStage
) {
}
