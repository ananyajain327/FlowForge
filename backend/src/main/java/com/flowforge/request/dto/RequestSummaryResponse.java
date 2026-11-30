package com.flowforge.request.dto;

import com.flowforge.request.RequestStatus;

import java.time.Instant;
import java.util.UUID;

public record RequestSummaryResponse(
    UUID id,
    String requestNumber,
    UUID workflowId,
    String workflowName,
    String workflowCode,
    String title,
    RequestStatus status,
    String currentStepName,
    UUID requesterUserId,
    String requesterName,
    UUID departmentId,
    String departmentName,
    Instant submittedAt,
    Instant createdAt,
    Instant updatedAt
) {}
