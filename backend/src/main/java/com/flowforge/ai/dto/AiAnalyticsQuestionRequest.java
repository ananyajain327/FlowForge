package com.flowforge.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public record AiAnalyticsQuestionRequest(
    @NotBlank(message = "Analytics question is required")
    @Size(min = 3, max = 1000, message = "Question must be between 3 and 1000 characters")
    String question,
    Instant startDate,
    Instant endDate,
    UUID departmentId,
    UUID workflowId
) {
}
