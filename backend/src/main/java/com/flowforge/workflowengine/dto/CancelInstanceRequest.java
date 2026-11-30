package com.flowforge.workflowengine.dto;

import jakarta.validation.constraints.Size;

public record CancelInstanceRequest(
    @Size(max = 500, message = "Cancellation reason must not exceed 500 characters")
    String reason
) {
    public CancelInstanceRequest {
        reason = reason == null || reason.isBlank() ? null : reason.trim();
    }
}
