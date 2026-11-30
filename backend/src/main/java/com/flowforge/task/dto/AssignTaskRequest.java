package com.flowforge.task.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Supports CLAIM, ASSIGN (or REASSIGN), and RELEASE actions.
 */
public record AssignTaskRequest(
    @NotBlank(message = "Assignment action is required (CLAIM, ASSIGN, RELEASE)")
    String action,

    UUID assigneeUserId,

    @Size(max = 500, message = "Notes must not exceed 500 characters")
    String notes
) {
    public AssignTaskRequest {
        action = action == null ? null : action.trim().toUpperCase();
        notes = notes == null || notes.isBlank() ? null : notes.trim();
    }
}
