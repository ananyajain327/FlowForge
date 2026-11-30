package com.flowforge.workflow.dto;

import java.util.List;

public record FieldValidationDto(
    Double minValue,
    Double maxValue,
    Integer minLength,
    Integer maxLength,
    String pattern,
    List<String> allowedExtensions
) {
    public FieldValidationDto {
        pattern = pattern == null || pattern.trim().isEmpty() ? null : pattern.trim();
        allowedExtensions = allowedExtensions == null ? null : List.copyOf(allowedExtensions);
    }
}
