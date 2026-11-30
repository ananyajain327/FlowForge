package com.flowforge.workflowengine.dto;

import com.flowforge.workflowengine.ExecutionEventType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record ExecutionEventResponse(
    UUID id,
    UUID instanceId,
    ExecutionEventType eventType,
    UUID stepId,
    String stepKey,
    String stepName,
    UUID actorUserId,
    String actorName,
    String description,
    Instant occurredAt,
    Map<String, Object> metadata
) {}
