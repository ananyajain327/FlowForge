package com.flowforge.workflow.dto;

import com.flowforge.workflow.WorkflowVersionStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WorkflowVersionResponse(
    UUID id,
    int versionNumber,
    WorkflowVersionStatus status,
    SlaConfigDto slaConfig,
    FormDefinitionDto form,
    List<WorkflowStepDto> steps,
    List<WorkflowTransitionDto> transitions,
    UUID publishedByUserId,
    String publishedByName,
    Instant publishedAt,
    UUID createdByUserId,
    String createdByName,
    Instant createdAt,
    Instant updatedAt
) {
}
