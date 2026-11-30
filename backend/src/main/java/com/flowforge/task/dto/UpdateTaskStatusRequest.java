package com.flowforge.task.dto;

import com.flowforge.task.TaskStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateTaskStatusRequest(
    @NotNull(message = "Task status is required")
    TaskStatus status,

    @Size(max = 500, message = "Notes must not exceed 500 characters")
    String notes
) {
    public UpdateTaskStatusRequest {
        notes = notes == null || notes.isBlank() ? null : notes.trim();
    }
}
