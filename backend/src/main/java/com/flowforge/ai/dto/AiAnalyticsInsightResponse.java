package com.flowforge.ai.dto;

import java.util.List;

public record AiAnalyticsInsightResponse(
    boolean aiGenerated,
    boolean mockMode,
    String provider,
    String model,
    String executiveSummary,
    List<String> findings,
    List<String> recommendations,
    String notice
) {
}
