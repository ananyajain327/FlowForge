package com.flowforge.ai.dto;

import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowValidationResponse;

import java.util.List;

public record AiWorkflowModifyResponse(
    boolean aiGenerated,
    boolean mockMode,
    String provider,
    String model,
    WorkflowRequest modifiedWorkflow,
    WorkflowValidationResponse validation,
    List<String> changesSummary,
    String notice
) {
}
