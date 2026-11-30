package com.flowforge.workflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record FormDefinitionDto(
    UUID id,

    @Size(max = 150, message = "Form title must not exceed 150 characters")
    String title,

    @Size(max = 500, message = "Form description must not exceed 500 characters")
    String description,

    @Valid
    List<FormFieldDto> fields
) {
    public FormDefinitionDto {
        title = title == null || title.trim().isEmpty() ? "Request Details" : title.trim();
        description = description == null || description.trim().isEmpty() ? null : description.trim();
        fields = fields == null ? List.of() : List.copyOf(fields);
    }
}
