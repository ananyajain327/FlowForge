package com.flowforge.workflow.dto;

import com.flowforge.workflow.TransitionRouteType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record WorkflowTransitionDto(
    UUID id,

    @NotBlank(message = "Source step key is required")
    String fromStepKey,

    @NotBlank(message = "Target step key is required")
    String toStepKey,

    @Size(max = 120, message = "Transition label must not exceed 120 characters")
    String label,

    TransitionRouteType routeType,

    @Valid
    ConditionGroupDto conditionGroup,

    int priorityOrder
) {
    public WorkflowTransitionDto {
        fromStepKey = fromStepKey == null ? null : fromStepKey.trim();
        toStepKey = toStepKey == null ? null : toStepKey.trim();
        label = label == null || label.trim().isEmpty() ? null : label.trim();
        routeType = routeType == null ? TransitionRouteType.NEXT : routeType;
    }
}
