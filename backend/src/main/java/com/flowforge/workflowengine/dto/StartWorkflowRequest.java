package com.flowforge.workflowengine.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.UUID;

public record StartWorkflowRequest(
    @NotNull(message = "Workflow ID is required")
    UUID workflowId,

    Map<String, Object> formData,

    @Size(max = 100, message = "Idempotency key must not exceed 100 characters")
    String idempotencyKey
) {
    public StartWorkflowRequest {
        idempotencyKey = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.trim();
        formData = formData == null ? Map.of() : formData;
    }
}
