package com.flowforge.ai.dto;

import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowValidationResponse;

import java.util.List;

public record AiWorkflowDraftResponse(
    boolean aiGenerated,
    boolean mockMode,
    String provider,
    String model,
    WorkflowRequest workflow,
    WorkflowValidationResponse validation,
    List<String> escalationSuggestions,
    List<String> notificationSuggestions,
    String notice
) {
}
