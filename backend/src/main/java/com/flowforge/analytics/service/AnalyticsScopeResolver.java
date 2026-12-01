package com.flowforge.analytics.service;

import com.flowforge.analytics.dto.AnalyticsFilter;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.user.RoleName;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class AnalyticsScopeResolver {

    private final DepartmentRepository departmentRepository;

    public AnalyticsScope resolve(CustomUserDetails principal, AnalyticsFilter filter) {
        UUID orgId = principal.getOrganizationId();
        Set<String> roles = principal.getRoleNames();

        boolean isAdmin = roles.contains(RoleName.ADMIN.name());
        boolean isManager = roles.contains(RoleName.MANAGER.name());
        boolean isApprover = roles.contains(RoleName.APPROVER.name());

        if (isAdmin) {
            return new AnalyticsScope(
                orgId, principal.getId(), true, true, true, false, null, null, null
            );
        }

        if (isManager) {
            Set<UUID> permittedDepts = new LinkedHashSet<>(
                departmentRepository.findIdsByOrganizationIdAndManagerId(orgId, principal.getId())
            );
            if (principal.getDepartmentId() != null) {
                permittedDepts.add(principal.getDepartmentId());
            }
            if (filter != null && filter.departmentId() != null
                && !permittedDepts.contains(filter.departmentId())) {
                throw new AccessDeniedException("You do not have permission to view analytics for this department");
            }
            return new AnalyticsScope(
                orgId, principal.getId(), false, true, isApprover, false, permittedDepts, null, null
            );
        }

        if (isApprover) {
            if (filter != null && filter.departmentId() != null
                && !filter.departmentId().equals(principal.getDepartmentId())) {
                throw new AccessDeniedException("You do not have permission to view analytics for other departments");
            }
            return new AnalyticsScope(
                orgId, principal.getId(), false, false, true, false,
                principal.getDepartmentId() != null ? Set.of(principal.getDepartmentId()) : Set.of(),
                null,
                principal.getId()
            );
        }

        if (filter != null && filter.departmentId() != null) {
            throw new AccessDeniedException("Requesters can only view their own request analytics");
        }
        return new AnalyticsScope(
            orgId, principal.getId(), false, false, false, true,
            Set.of(),
            principal.getId(),
            null
        );
    }

    public void requireManagerOrAdmin(AnalyticsScope scope, String resourceName) {
        if (!scope.admin() && !scope.manager()) {
            throw new AccessDeniedException("Manager or Administrator role is required to access " + resourceName);
        }
    }
}
