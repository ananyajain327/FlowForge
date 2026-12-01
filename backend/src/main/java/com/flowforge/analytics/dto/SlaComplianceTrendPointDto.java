package com.flowforge.analytics.dto;

public record SlaComplianceTrendPointDto(
    String bucket,
    long total,
    long withinSla,
    long breached,
    double complianceRate
) {
}
