package com.flowforge.workflow.dto;

import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record CreateWorkflowTemplateRequest(
    UUID sourceWorkflowId,

    @Size(max = 150, message = "Template name must not exceed 150 characters")
    String name,

    @Size(max = 500, message = "Description must not exceed 500 characters")
    String description,

    @Size(max = 80, message = "Category must not exceed 80 characters")
    String category,

    List<String> tags,

    WorkflowRequest definition
) {
}
