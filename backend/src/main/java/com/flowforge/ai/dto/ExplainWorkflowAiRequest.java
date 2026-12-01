package com.flowforge.ai.dto;

import com.flowforge.workflow.dto.WorkflowRequest;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record ExplainWorkflowAiRequest(
    UUID workflowId,
    WorkflowRequest draft,
    @Size(max = 1000, message = "Question must not exceed 1000 characters")
    String question
) {
}
