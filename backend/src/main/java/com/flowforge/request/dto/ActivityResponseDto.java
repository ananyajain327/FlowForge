package com.flowforge.request.dto;

import java.time.Instant;
import java.util.UUID;

public record ActivityResponseDto(
    UUID id,
    UUID actorUserId,
    String actorName,
    String action,
    String details,
    Instant occurredAt
) {}
