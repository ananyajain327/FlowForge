package com.flowforge.workflowengine.dto;

import com.flowforge.workflowengine.InstanceStatus;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record WorkflowInstanceResponse(
    UUID id,
    UUID workflowId,
    String workflowName,
    String workflowCode,
    UUID workflowVersionId,
    int versionNumber,
    UUID organizationId,
    UUID initiatedByUserId,
    String initiatedByName,
    UUID currentStepId,
    String currentStepKey,
    String currentStepName,
    InstanceStatus status,
    Instant startedAt,
    Instant completedAt,
    Instant updatedAt,
    Map<String, Object> formData
) {}
