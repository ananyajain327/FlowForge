package com.flowforge.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RequestInfoRequest(
    @NotBlank(message = "Reason is required when requesting information")
    @Size(max = 1000, message = "Reason must not exceed 1000 characters")
    String reason,

    @Size(max = 2000, message = "Comments must not exceed 2000 characters")
    String comments
) {
    public RequestInfoRequest {
        reason = reason == null ? null : reason.trim();
        comments = comments == null || comments.isBlank() ? null : comments.trim();
    }
}
