package com.flowforge.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record UpdateUserRequest(
    @NotBlank(message = "Full name is required")
    @Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
    String fullName,

    UUID departmentId
) {
    public UpdateUserRequest {
        fullName = fullName == null ? null : fullName.trim();
    }
}
