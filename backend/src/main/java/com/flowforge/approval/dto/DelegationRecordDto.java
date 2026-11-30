package com.flowforge.approval.dto;

import java.time.Instant;
import java.util.UUID;

public record DelegationRecordDto(
    UUID id,
    UUID taskId,
    UUID fromUserId,
    String fromUserName,
    UUID toUserId,
    String toUserName,
    String reason,
    Instant delegatedAt
) {}
