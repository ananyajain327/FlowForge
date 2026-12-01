package com.flowforge.ai.dto;

public record AiWorkflowExplanationResponse(
    boolean aiGenerated,
    boolean mockMode,
    String provider,
    String model,
    String workflowName,
    String explanation
) {
}
