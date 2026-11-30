package com.flowforge.approval.dto;

import jakarta.validation.constraints.Size;

import java.util.Map;

public record ResubmitRequestDto(
    Map<String, Object> formData,

    @Size(max = 1000, message = "Notes must not exceed 1000 characters")
    String notes
) {
    public ResubmitRequestDto {
        formData = formData == null ? Map.of() : formData;
        notes = notes == null || notes.isBlank() ? null : notes.trim();
    }
}
