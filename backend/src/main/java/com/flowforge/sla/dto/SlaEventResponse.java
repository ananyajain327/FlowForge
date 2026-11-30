package com.flowforge.sla.dto;

import com.flowforge.sla.SlaEventType;

import java.time.Instant;
import java.util.UUID;

public record SlaEventResponse(
    UUID id,
    UUID taskId,
    SlaEventType eventType,
    String details,
    Instant occurredAt
) {}
