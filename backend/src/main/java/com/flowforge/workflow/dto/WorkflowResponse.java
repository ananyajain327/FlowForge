package com.flowforge.workflow.dto;

import com.flowforge.workflow.WorkflowStatus;

import java.time.Instant;
import java.util.UUID;

public record WorkflowResponse(
    UUID id,
    UUID organizationId,
    String name,
    String code,
    String description,
    String category,
    WorkflowStatus status,
    int currentVersionNumber,
    Integer publishedVersionNumber,
    UUID createdByUserId,
    String createdByName,
    UUID updatedByUserId,
    String updatedByName,
    Instant createdAt,
    Instant updatedAt,
    WorkflowVersionResponse activeVersion
) {
}
