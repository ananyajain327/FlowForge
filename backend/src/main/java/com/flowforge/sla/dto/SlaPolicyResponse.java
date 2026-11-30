package com.flowforge.sla.dto;

import com.flowforge.sla.SlaDurationUnit;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record SlaPolicyResponse(
    UUID id,
    UUID organizationId,
    String name,
    String description,
    UUID workflowId,
    String workflowName,
    UUID workflowStepId,
    String workflowStepName,
    int durationValue,
    SlaDurationUnit durationUnit,
    int warningThresholdPercent,
    Map<String, Integer> priorityDurations,
    boolean escalationEnabled,
    int maxEscalationLevel,
    boolean active,
    List<EscalationRuleDto> escalationRules,
    Instant createdAt,
    Instant updatedAt
) {}
