package com.flowforge.ai.dto;

import com.flowforge.workflow.dto.WorkflowRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ModifyWorkflowAiRequest(
    @NotNull(message = "Current workflow draft is required")
    @Valid
    WorkflowRequest currentDraft,

    @NotBlank(message = "Modification instruction is required")
    @Size(min = 5, max = 2000, message = "Instruction must be between 5 and 2000 characters")
    String instruction
) {
}
