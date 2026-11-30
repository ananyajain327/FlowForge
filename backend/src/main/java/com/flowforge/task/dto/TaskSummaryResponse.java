package com.flowforge.task.dto;

import com.flowforge.task.TaskPriority;
import com.flowforge.task.TaskStatus;
import com.flowforge.task.TaskType;

import java.time.Instant;
import java.util.UUID;

public record TaskSummaryResponse(
    UUID id,
    String taskNumber,
    UUID requestId,
    String requestNumber,
    String requestTitle,
    UUID workflowId,
    String workflowName,
    UUID workflowInstanceId,
    UUID workflowStepId,
    String stepName,
    UUID assignedUserId,
    String assignedUserName,
    String assignedRoleName,
    UUID assignedDepartmentId,
    String assignedDepartmentName,
    String title,
    TaskType taskType,
    TaskPriority priority,
    TaskStatus status,
    Instant dueAt,
    boolean overdue,
    Instant assignedAt,
    Instant completedAt,
    Instant createdAt
) {}
