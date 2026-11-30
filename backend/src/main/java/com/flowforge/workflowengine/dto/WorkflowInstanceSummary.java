package com.flowforge.workflowengine.dto;

import com.flowforge.workflowengine.InstanceStatus;

import java.time.Instant;
import java.util.UUID;

public record WorkflowInstanceSummary(
    UUID id,
    UUID workflowId,
    String workflowName,
    String workflowCode,
    int versionNumber,
    UUID initiatedByUserId,
    String initiatedByName,
    String currentStepKey,
    String currentStepName,
    InstanceStatus status,
    Instant startedAt,
    Instant completedAt,
    Instant updatedAt
) {}
