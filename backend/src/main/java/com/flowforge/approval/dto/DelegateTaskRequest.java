package com.flowforge.approval.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record DelegateTaskRequest(
    @NotNull(message = "Target user ID is required")
    UUID targetUserId,

    @Size(max = 1000, message = "Reason must not exceed 1000 characters")
    String reason
) {
    public DelegateTaskRequest {
        reason = reason == null || reason.isBlank() ? null : reason.trim();
    }
}
