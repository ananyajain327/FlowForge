package com.flowforge.request.dto;

import com.flowforge.request.RequestStatus;
import com.flowforge.task.dto.TaskSummaryResponse;
import com.flowforge.workflowengine.dto.ExecutionEventResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record RequestDetailResponse(
    UUID id,
    String requestNumber,
    UUID organizationId,
    UUID departmentId,
    String departmentName,
    UUID workflowId,
    String workflowName,
    String workflowCode,
    UUID workflowVersionId,
    Integer versionNumber,
    UUID workflowInstanceId,
    UUID requesterUserId,
    String requesterName,
    String title,
    String description,
    RequestStatus status,
    String currentStepKey,
    String currentStepName,
    Map<String, Object> formData,
    Instant submittedAt,
    Instant completedAt,
    Instant createdAt,
    Instant updatedAt,
    List<TaskSummaryResponse> tasks,
    List<ExecutionEventResponse> executionHistory,
    List<ActivityResponseDto> activity,
    List<CommentResponseDto> comments
) {}
