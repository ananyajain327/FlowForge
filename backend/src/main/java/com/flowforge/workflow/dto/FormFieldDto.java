package com.flowforge.workflow.dto;

import com.flowforge.workflow.FormFieldType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record FormFieldDto(
    UUID id,

    @NotBlank(message = "Field key is required")
    @Size(max = 80, message = "Field key must not exceed 80 characters")
    String fieldKey,

    @NotBlank(message = "Field label is required")
    @Size(max = 150, message = "Field label must not exceed 150 characters")
    String label,

    @NotNull(message = "Field type is required")
    FormFieldType fieldType,

    @Size(max = 500, message = "Description must not exceed 500 characters")
    String description,

    @Size(max = 200, message = "Placeholder must not exceed 200 characters")
    String placeholder,

    @Size(max = 500, message = "Default value must not exceed 500 characters")
    String defaultValue,

    boolean required,

    List<String> options,

    @Valid
    FieldValidationDto validation,

    int displayOrder
) {
    public FormFieldDto {
        fieldKey = fieldKey == null ? null : fieldKey.trim();
        label = label == null ? null : label.trim();
        description = trimToNull(description);
        placeholder = trimToNull(placeholder);
        defaultValue = trimToNull(defaultValue);
        options = options == null ? List.of() : options.stream()
            .filter(opt -> opt != null && !opt.trim().isEmpty())
            .map(String::trim)
            .toList();
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
