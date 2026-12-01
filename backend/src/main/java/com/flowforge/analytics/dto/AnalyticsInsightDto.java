package com.flowforge.analytics.dto;

public record AnalyticsInsightDto(
    String id,
    String severity,
    String category,
    String title,
    String description,
    String metricLabel,
    String metricValue
) {
}
