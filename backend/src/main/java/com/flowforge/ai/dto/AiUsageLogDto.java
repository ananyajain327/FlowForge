package com.flowforge.ai.dto;

import com.flowforge.ai.entity.AiUsageLog;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AiUsageLogDto(
    UUID id,
    UUID userId,
    String featureType,
    String provider,
    String model,
    Integer promptTokens,
    Integer completionTokens,
    Integer totalTokens,
    BigDecimal estimatedCostUsd,
    long latencyMs,
    boolean success,
    boolean mockMode,
    String errorMessage,
    Instant createdAt
) {
    public static AiUsageLogDto from(AiUsageLog u) {
        return new AiUsageLogDto(
            u.getId(),
            u.getUserId(),
            u.getFeatureType(),
            u.getProvider(),
            u.getModel(),
            u.getPromptTokens(),
            u.getCompletionTokens(),
            u.getTotalTokens(),
            u.getEstimatedCostUsd(),
            u.getLatencyMs(),
            u.isSuccess(),
            u.isMockMode(),
            u.getErrorMessage(),
            u.getCreatedAt()
        );
    }
}
