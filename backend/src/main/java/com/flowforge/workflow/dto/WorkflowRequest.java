package com.flowforge.workflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Locale;

public record WorkflowRequest(
    @NotBlank(message = "Workflow name is required")
    @Size(min = 2, max = 150, message = "Workflow name must be between 2 and 150 characters")
    String name,

    @Size(max = 80, message = "Workflow code must not exceed 80 characters")
    String code,

    @Size(max = 1000, message = "Workflow description must not exceed 1000 characters")
    String description,

    @NotBlank(message = "Workflow category is required")
    @Size(max = 80, message = "Category must not exceed 80 characters")
    String category,

    @Valid
    SlaConfigDto slaConfig,

    @Valid
    FormDefinitionDto form,

    @Valid
    List<WorkflowStepDto> steps,

    @Valid
    List<WorkflowTransitionDto> transitions
) {
    public WorkflowRequest {
        name = name == null ? null : name.trim();
        code = code == null || code.trim().isEmpty() ? null : code.trim().toUpperCase(Locale.ROOT);
        description = description == null || description.trim().isEmpty() ? null : description.trim();
        category = category == null ? null : category.trim();
    }
}
