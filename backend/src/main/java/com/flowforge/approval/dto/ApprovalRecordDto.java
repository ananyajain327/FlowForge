package com.flowforge.approval.dto;

import com.flowforge.approval.ApprovalDecision;

import java.time.Instant;
import java.util.UUID;

public record ApprovalRecordDto(
    UUID id,
    UUID requestId,
    UUID workflowInstanceId,
    UUID taskId,
    String taskNumber,
    UUID workflowStepId,
    String stepName,
    UUID approverUserId,
    String approverName,
    ApprovalDecision decision,
    String comments,
    String reason,
    boolean internalOnly,
    UUID delegatedFromUserId,
    String delegatedFromName,
    UUID delegatedToUserId,
    String delegatedToName,
    Instant decidedAt
) {}
