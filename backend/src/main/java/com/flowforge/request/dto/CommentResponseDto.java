package com.flowforge.request.dto;

import java.time.Instant;
import java.util.UUID;

public record CommentResponseDto(
    UUID id,
    UUID authorUserId,
    String authorName,
    String body,
    Instant createdAt,
    Instant updatedAt
) {}
