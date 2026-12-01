package com.flowforge.analytics.dto;

import java.util.List;

public record EscalationAnalyticsResponse(
    long totalEscalations,
    List<LabelCountDto> byLevel,
    List<LabelCountDto> byDepartment,
    List<LabelCountDto> byWorkflow,
    List<LabelCountDto> overTime,
    List<LabelCountDto> topSteps
) {
    public record LabelCountDto(String label, long count) {
    }
}
