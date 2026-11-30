package com.flowforge.request.dto;

import jakarta.validation.constraints.Size;

public record CancelRequestDto(
    @Size(max = 500, message = "Cancellation reason must not exceed 500 characters")
    String reason
) {
    public CancelRequestDto {
        reason = reason == null || reason.isBlank() ? null : reason.trim();
    }
}
