package com.flowforge.workflow.dto;

import jakarta.validation.constraints.Min;

public record SlaConfigDto(
    @Min(value = 1, message = "Default SLA target hours must be at least 1")
    Integer defaultTargetHours,

    @Min(value = 1, message = "Reminder hours must be at least 1")
    Integer reminderBeforeHours,

    Boolean escalationEnabled
) {
}
