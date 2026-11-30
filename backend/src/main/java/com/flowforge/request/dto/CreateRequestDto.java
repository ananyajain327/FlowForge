package com.flowforge.request.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.UUID;

public record CreateRequestDto(
    @NotNull(message = "Workflow ID is required")
    UUID workflowId,

    UUID departmentId,

    @NotBlank(message = "Request title is required")
    @Size(max = 200, message = "Title must not exceed 200 characters")
    String title,

    @Size(max = 1000, message = "Description must not exceed 1000 characters")
    String description,

    Map<String, Object> formData,

    boolean saveAsDraft,

    @Size(max = 100, message = "Idempotency key must not exceed 100 characters")
    String idempotencyKey
) {
    public CreateRequestDto {
        title = title == null ? null : title.trim();
        description = description == null || description.isBlank() ? null : description.trim();
        formData = formData == null ? Map.of() : formData;
        idempotencyKey = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.trim();
    }
}
