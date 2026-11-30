package com.flowforge.sla.dto;

import com.flowforge.sla.EscalationTargetType;

import java.time.Instant;
import java.util.UUID;

public record EscalationResponse(
    UUID id,
    UUID slaRecordId,
    UUID taskId,
    String taskNumber,
    String taskTitle,
    UUID requestId,
    String requestNumber,
    String workflowName,
    int escalationLevel,
    EscalationTargetType targetType,
    UUID targetUserId,
    String targetUserName,
    String notes,
    Instant escalatedAt
) {}
