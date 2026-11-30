package com.flowforge.workflow.dto;

import com.flowforge.user.RoleName;
import com.flowforge.workflow.ApprovalPolicy;
import com.flowforge.workflow.AssigneeType;
import com.flowforge.workflow.StepType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.UUID;

public record WorkflowStepDto(
    UUID id,

    @NotBlank(message = "Step key is required")
    @Size(max = 80, message = "Step key must not exceed 80 characters")
    String stepKey,

    @NotBlank(message = "Step name is required")
    @Size(max = 150, message = "Step name must not exceed 150 characters")
    String name,

    @Size(max = 500, message = "Step description must not exceed 500 characters")
    String description,

    @NotNull(message = "Step type is required")
    StepType stepType,

    int stepOrder,

    AssigneeType assigneeType,

    RoleName assigneeRole,

    UUID assigneeUserId,

    String assigneeUserName,

    ApprovalPolicy approvalPolicy,

    @Min(value = 1, message = "Approval deadline hours must be at least 1")
    Integer approvalDeadlineHours,

    Boolean required,

    Boolean allowReassignment,

    Map<String, Object> config,

    int posX,

    int posY
) {
    public WorkflowStepDto {
        stepKey = stepKey == null ? null : stepKey.trim();
        name = name == null ? null : name.trim();
        description = description == null || description.trim().isEmpty() ? null : description.trim();
        required = required == null ? Boolean.TRUE : required;
        allowReassignment = allowReassignment == null ? Boolean.TRUE : allowReassignment;
    }
}
