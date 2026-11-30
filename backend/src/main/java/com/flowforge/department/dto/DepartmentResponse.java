package com.flowforge.department.dto;

import com.flowforge.department.DepartmentStatus;

import java.time.Instant;
import java.util.UUID;

public record DepartmentResponse(
    UUID id,
    UUID organizationId,
    String name,
    String code,
    String description,
    UUID managerUserId,
    String managerName,
    String managerEmail,
    DepartmentStatus status,
    long userCount,
    Instant createdAt,
    Instant updatedAt
) {
}
