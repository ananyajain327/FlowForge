package com.flowforge.user.dto;

import com.flowforge.user.User;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Safe user representation exposed across user, department, and admin endpoints.
 * Never includes passwordHash or internal security credentials.
 */
public record UserResponse(
    UUID id,
    String fullName,
    String email,
    UUID organizationId,
    String organizationName,
    UUID departmentId,
    String departmentName,
    Set<String> roles,
    boolean active,
    Instant createdAt,
    Instant updatedAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(
            user.getId(),
            user.getFullName(),
            user.getEmail(),
            user.getOrganization().getId(),
            user.getOrganization().getName(),
            user.getDepartment() != null ? user.getDepartment().getId() : null,
            user.getDepartment() != null ? user.getDepartment().getName() : null,
            user.getRoles().stream()
                .map(role -> role.getName().name())
                .collect(Collectors.toUnmodifiableSet()),
            user.isActive(),
            user.getCreatedAt(),
            user.getUpdatedAt()
        );
    }
}
