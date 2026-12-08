package com.flowforge.analytics.dto;

import java.util.UUID;

public record WorkflowRecommendationDto(
    String id,
    String category,
    String severity,
    UUID workflowId,
    String workflowName,
    String title,
    String explanation,
    String suggestedAction,
    boolean userControlled
) {}
