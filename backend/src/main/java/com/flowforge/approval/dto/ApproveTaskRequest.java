package com.flowforge.approval.dto;

import jakarta.validation.constraints.Size;

public record ApproveTaskRequest(
    @Size(max = 2000, message = "Comments must not exceed 2000 characters")
    String comments,

    boolean internalOnly
) {
    public ApproveTaskRequest {
        comments = comments == null || comments.isBlank() ? null : comments.trim();
    }
}
