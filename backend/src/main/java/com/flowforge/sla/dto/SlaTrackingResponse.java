package com.flowforge.sla.dto;

import com.flowforge.sla.SlaStatus;
import com.flowforge.task.TaskPriority;

import java.time.Instant;
import java.util.UUID;

public record SlaTrackingResponse(
    UUID id,
    UUID taskId,
    String taskNumber,
    String taskTitle,
    TaskPriority taskPriority,
    UUID requestId,
    String requestNumber,
    UUID workflowId,
    String workflowName,
    UUID workflowStepId,
    String stepName,
    UUID assignedUserId,
    String assignedUserName,
    String departmentName,
    UUID slaPolicyId,
    String slaPolicyName,
    Instant startedAt,
    Instant dueAt,
    Instant warningAt,
    Instant pausedAt,
    long totalPausedSeconds,
    Instant completedAt,
    Long actualDurationSeconds,
    Boolean withinSla,
    SlaStatus status,
    boolean overdue,
    long elapsedSeconds,
    long remainingSeconds,
    int currentEscalationLevel,
    Instant lastEscalatedAt
) {}
