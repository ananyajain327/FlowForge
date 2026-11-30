package com.flowforge.workflow.dto;

import com.flowforge.workflow.WorkflowStatus;

import java.time.Instant;
import java.util.UUID;

public record WorkflowSummaryResponse(
    UUID id,
    String name,
    String code,
    String description,
    String category,
    WorkflowStatus status,
    int currentVersionNumber,
    Integer publishedVersionNumber,
    int stepCount,
    int formFieldCount,
    String updatedByName,
    Instant createdAt,
    Instant updatedAt
) {
}
