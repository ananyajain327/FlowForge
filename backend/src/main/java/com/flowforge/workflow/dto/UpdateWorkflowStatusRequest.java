package com.flowforge.workflow.dto;

import com.flowforge.workflow.WorkflowStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateWorkflowStatusRequest(
    @NotNull(message = "Workflow status is required")
    WorkflowStatus status
) {
}
