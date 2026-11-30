package com.flowforge.organization.dto;

import com.flowforge.organization.OrganizationStatus;

import java.time.Instant;
import java.util.UUID;

public record OrganizationResponse(
    UUID id,
    String name,
    String slug,
    String description,
    String contactEmail,
    String contactPhone,
    String industry,
    OrganizationStatus status,
    long totalUsers,
    long totalDepartments,
    Instant createdAt,
    Instant updatedAt
) {
}
