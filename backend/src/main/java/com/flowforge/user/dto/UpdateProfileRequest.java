package com.flowforge.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Allows authenticated users to update only permitted profile details.
 * Roles, organization, account status, and email cannot be changed here.
 */
public record UpdateProfileRequest(
    @NotBlank(message = "Full name is required")
    @Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
    String fullName
) {
}
