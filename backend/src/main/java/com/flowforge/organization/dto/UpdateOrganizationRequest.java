package com.flowforge.organization.dto;

import com.flowforge.common.util.SlugUtils;
import com.flowforge.organization.OrganizationStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateOrganizationRequest(
    @NotBlank(message = "Organization name is required")
    @Size(min = 2, max = 150, message = "Organization name must be between 2 and 150 characters")
    String name,

    @Size(max = 100, message = "Organization slug must not exceed 100 characters")
    @Pattern(
        regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$",
        message = "Slug may contain only lowercase letters, numbers, and single hyphens"
    )
    String slug,

    @Size(max = 500, message = "Description must not exceed 500 characters")
    String description,

    @Email(message = "Please provide a valid organization email address")
    @Size(max = 190, message = "Organization email must not exceed 190 characters")
    String contactEmail,

    @Size(max = 40, message = "Contact information must not exceed 40 characters")
    String contactPhone,

    @Size(max = 100, message = "Industry must not exceed 100 characters")
    String industry,

    OrganizationStatus status
) {
    public UpdateOrganizationRequest {
        name = name == null ? null : name.trim();
        slug = SlugUtils.normalizeSlug(slug);
        description = trimToNull(description);
        contactEmail = trimToNull(contactEmail);
        contactPhone = trimToNull(contactPhone);
        industry = trimToNull(industry);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
