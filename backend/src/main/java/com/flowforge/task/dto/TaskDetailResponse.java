package com.flowforge.task.dto;

import com.flowforge.request.dto.ActivityResponseDto;
import com.flowforge.request.dto.CommentResponseDto;
import com.flowforge.task.TaskPriority;
import com.flowforge.task.TaskStatus;
import com.flowforge.task.TaskType;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record TaskDetailResponse(
    UUID id,
    String taskNumber,
    UUID organizationId,
    UUID requestId,
    String requestNumber,
    String requestTitle,
    String requesterName,
    String departmentName,
    UUID workflowId,
    String workflowName,
    UUID workflowInstanceId,
    UUID workflowStepId,
    String stepKey,
    String stepName,
    String stepDescription,
    UUID assignedUserId,
    String assignedUserName,
    String assignedRoleName,
    UUID assignedDepartmentId,
    String assignedDepartmentName,
    String title,
    String description,
    TaskType taskType,
    TaskPriority priority,
    TaskStatus status,
    Instant dueAt,
    boolean overdue,
    Instant assignedAt,
    Instant completedAt,
    Instant createdAt,
    Instant updatedAt,
    Map<String, Object> formData,
    List<TaskAssignmentDto> assignments,
    List<ActivityResponseDto> activity,
    List<CommentResponseDto> comments
) {}
