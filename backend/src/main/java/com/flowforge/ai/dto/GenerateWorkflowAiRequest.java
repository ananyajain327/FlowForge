package com.flowforge.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GenerateWorkflowAiRequest(
    @NotBlank(message = "Workflow description prompt is required")
    @Size(min = 10, max = 4000, message = "Prompt must be between 10 and 4000 characters")
    String prompt
) {
}
