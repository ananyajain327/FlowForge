package com.flowforge.user.dto;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record UserProfileResponse(
    UUID id,
    String fullName,
    String email,
    UUID organizationId,
    String organizationName,
    UUID departmentId,
    String departmentName,
    Set<String> roles,
    boolean active,
    Instant createdAt
) {
}
