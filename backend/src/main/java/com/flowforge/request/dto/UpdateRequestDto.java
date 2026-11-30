package com.flowforge.request.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.UUID;

public record UpdateRequestDto(
    @NotBlank(message = "Request title is required")
    @Size(max = 200, message = "Title must not exceed 200 characters")
    String title,

    @Size(max = 1000, message = "Description must not exceed 1000 characters")
    String description,

    UUID departmentId,

    Map<String, Object> formData
) {
    public UpdateRequestDto {
        title = title == null ? null : title.trim();
        description = description == null || description.isBlank() ? null : description.trim();
        formData = formData == null ? Map.of() : formData;
    }
}
