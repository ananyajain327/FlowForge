package com.flowforge.department.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;
import java.util.UUID;

public record UpdateDepartmentRequest(
    @NotBlank(message = "Department name is required")
    @Size(min = 2, max = 120, message = "Department name must be between 2 and 120 characters")
    String name,

    @Size(max = 50, message = "Department code must not exceed 50 characters")
    @Pattern(
        regexp = "^[A-Z0-9_-]+$",
        message = "Department code may contain only uppercase letters, numbers, hyphens, and underscores"
    )
    String code,

    @Size(max = 500, message = "Description must not exceed 500 characters")
    String description,

    UUID managerUserId
) {
    public UpdateDepartmentRequest {
        name = name == null ? null : name.trim();
        code = normalizeCode(code);
        description = trimToNull(description);
    }

    private static String normalizeCode(String rawCode) {
        if (rawCode == null) {
            return null;
        }
        String trimmed = rawCode.trim().toUpperCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
