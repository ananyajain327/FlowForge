package com.flowforge.department.dto;

import com.flowforge.department.DepartmentStatus;

import java.util.UUID;

public record DepartmentStatsResponse(
    UUID departmentId,
    String departmentName,
    String code,
    DepartmentStatus status,
    UUID managerUserId,
    String managerName,
    long totalUsers,
    long activeUsers,
    long inactiveUsers
) {
}
