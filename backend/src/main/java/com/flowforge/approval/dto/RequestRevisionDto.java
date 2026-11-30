package com.flowforge.approval.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record RequestRevisionDto(
    UUID id,
    int revisionNumber,
    UUID submittedByUserId,
    String submittedByName,
    Map<String, Object> formData,
    String notes,
    Instant createdAt
) {}
