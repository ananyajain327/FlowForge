package com.flowforge.organization.dto;

import com.flowforge.organization.OrganizationStatus;

import java.util.List;
import java.util.UUID;

public record OrganizationDashboardResponse(
    UUID organizationId,
    String organizationName,
    OrganizationStatus organizationStatus,
    long totalUsers,
    long activeUsers,
    long inactiveUsers,
    long pendingInvitations,
    long totalDepartments,
    long activeDepartments,
    List<DepartmentUserCount> usersByDepartment,
    List<RoleUserCount> usersByRole
) {
    public record DepartmentUserCount(String departmentName, long count) {
    }

    public record RoleUserCount(String role, long count) {
    }
}
