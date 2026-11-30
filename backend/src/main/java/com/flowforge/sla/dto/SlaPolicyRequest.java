package com.flowforge.sla.dto;

import com.flowforge.sla.SlaDurationUnit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record SlaPolicyRequest(
    @NotBlank(message = "Policy name is required")
    @Size(max = 150, message = "Policy name must not exceed 150 characters")
    String name,

    @Size(max = 500, message = "Description must not exceed 500 characters")
    String description,

    UUID workflowId,
    UUID workflowStepId,

    @Min(value = 1, message = "SLA duration must be at least 1")
    int durationValue,

    @NotNull(message = "Duration unit is required")
    SlaDurationUnit durationUnit,

    @Min(value = 1, message = "Warning threshold must be between 1 and 99")
    @Max(value = 99, message = "Warning threshold must be between 1 and 99")
    int warningThresholdPercent,

    Map<String, Integer> priorityDurations,

    boolean escalationEnabled,

    @Min(value = 0, message = "Max escalation level cannot be negative")
    @Max(value = 10, message = "Max escalation level cannot exceed 10")
    int maxEscalationLevel,

    Boolean active,

    @Valid
    List<EscalationRuleDto> escalationRules
) {
    public SlaPolicyRequest {
        name = name == null ? null : name.trim();
        description = description == null || description.isBlank() ? null : description.trim();
        priorityDurations = priorityDurations == null ? Map.of() : priorityDurations;
        escalationRules = escalationRules == null ? List.of() : escalationRules;
    }
}
