package com.flowforge.task.dto;

import java.time.Instant;
import java.util.UUID;

public record TaskAssignmentDto(
    UUID id,
    UUID assigneeUserId,
    String assigneeUserName,
    String assigneeRoleName,
    UUID assignedByUserId,
    String assignedByName,
    String action,
    String notes,
    Instant assignedAt
) {}
