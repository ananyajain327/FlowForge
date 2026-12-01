package com.flowforge.ai.dto;

import java.util.List;

public record AiUsageSummaryResponse(
    long totalRequests,
    long failedRequests,
    long totalTokens,
    boolean costAvailable,
    String costNotice,
    List<FeatureCountDto> byFeature
) {
    public record FeatureCountDto(String featureType, long count) {
    }
}
