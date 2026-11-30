package com.flowforge.sla.dto;

import com.flowforge.sla.EscalationTargetType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record EscalationRuleDto(
    UUID id,

    @Min(value = 1, message = "Escalation level must be at least 1")
    int escalationLevel,

    @Min(value = 0, message = "Delay after deadline must be non-negative")
    int delayAfterDeadlineMinutes,

    @NotNull(message = "Escalation target type is required")
    EscalationTargetType targetType,

    UUID targetUserId,
    String targetUserName,
    boolean reassignTask
) {}
