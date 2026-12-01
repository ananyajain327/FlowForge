package com.flowforge.organization;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.exception.ConflictException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.SlugUtils;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.invitation.InvitationRepository;
import com.flowforge.invitation.InvitationStatus;
import com.flowforge.organization.dto.CreateOrganizationRequest;
import com.flowforge.organization.dto.OrganizationDashboardResponse;
import com.flowforge.organization.dto.OrganizationResponse;
import com.flowforge.organization.dto.UpdateOrganizationRequest;
import com.flowforge.user.RoleName;
import com.flowforge.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrganizationService {

    private final OrganizationRepository organizationRepository;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final InvitationRepository invitationRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public OrganizationResponse createOrganization(CreateOrganizationRequest request) {
        String resolvedSlug = resolveSlugForCreate(request.slug(), request.name());

        Organization organization = new Organization();
        organization.setName(request.name());
        organization.setSlug(resolvedSlug);
        organization.setDescription(request.description());
        organization.setContactEmail(request.contactEmail());
        organization.setContactPhone(request.contactPhone());
        organization.setIndustry(request.industry());
        organization.setStatus(OrganizationStatus.ACTIVE);

        Organization saved = organizationRepository.save(organization);
        log.info("Created organization id={} slug={}", saved.getId(), saved.getSlug());
        return toResponse(saved, 0L, 0L);
    }

    @Transactional(readOnly = true)
    public OrganizationResponse getMyOrganization(UUID currentOrganizationId) {
        Organization org = organizationRepository.findById(NullSafe.uuid(currentOrganizationId))
            .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        return buildResponse(org);
    }

    @Transactional(readOnly = true)
    public OrganizationResponse getOrganizationById(UUID organizationId, UUID currentOrganizationId) {
        assertSameOrganization(organizationId, currentOrganizationId);
        Organization org = organizationRepository.findById(NullSafe.uuid(organizationId))
            .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        return buildResponse(org);
    }

    @Transactional
    public OrganizationResponse updateOrganization(
        UUID organizationId,
        UUID currentOrganizationId,
        UpdateOrganizationRequest request
    ) {
        assertSameOrganization(organizationId, currentOrganizationId);
        Organization org = organizationRepository.findById(NullSafe.uuid(organizationId))
            .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        if (request.slug() != null) {
            if (organizationRepository.existsBySlugIgnoreCaseAndIdNot(request.slug(), organizationId)) {
                throw new ConflictException("An organization with slug '" + request.slug() + "' already exists");
            }
            org.setSlug(request.slug());
        }

        org.setName(request.name());
        org.setDescription(request.description());
        org.setContactEmail(request.contactEmail());
        org.setContactPhone(request.contactPhone());
        org.setIndustry(request.industry());
        if (request.status() != null) {
            org.setStatus(request.status());
        }

        Organization saved = organizationRepository.save(org);
        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(saved.getId())
            .action("ORGANIZATION_SETTINGS_UPDATED")
            .entityType("ORGANIZATION")
            .entityId(saved.getId().toString())
            .entityDisplay(saved.getName())
            .outcome(AuditOutcome.SUCCESS)
            .newState("name=" + saved.getName() + ",status=" + saved.getStatus())
            .build());
        log.info("Updated organization id={} slug={}", saved.getId(), saved.getSlug());
        return buildResponse(saved);
    }

    @Transactional
    public OrganizationDashboardResponse getDashboardSummary(UUID currentOrganizationId) {
        Organization org = organizationRepository.findById(NullSafe.uuid(currentOrganizationId))
            .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        invitationRepository.markExpiredInvitations(currentOrganizationId, Instant.now());

        long totalUsers = userRepository.countByOrganizationId(currentOrganizationId);
        long activeUsers = userRepository.countByOrganizationIdAndActive(currentOrganizationId, true);
        long inactiveUsers = Math.max(0L, totalUsers - activeUsers);
        long pendingInvitations = invitationRepository.countByOrganizationIdAndStatus(
            currentOrganizationId, InvitationStatus.PENDING
        );
        long totalDepartments = departmentRepository.countByOrganizationId(currentOrganizationId);
        long activeDepartments = departmentRepository.countByOrganizationIdAndStatus(
            currentOrganizationId, DepartmentStatus.ACTIVE
        );

        List<OrganizationDashboardResponse.DepartmentUserCount> usersByDepartment = userRepository
            .countUsersByDepartment(currentOrganizationId)
            .stream()
            .map(row -> new OrganizationDashboardResponse.DepartmentUserCount(
                String.valueOf(row[0]),
                ((Number) row[1]).longValue()
            ))
            .toList();

        List<OrganizationDashboardResponse.RoleUserCount> usersByRole = userRepository
            .countUsersByRole(currentOrganizationId)
            .stream()
            .map(row -> new OrganizationDashboardResponse.RoleUserCount(
                row[0] instanceof RoleName roleName ? roleName.name() : String.valueOf(row[0]),
                ((Number) row[1]).longValue()
            ))
            .toList();

        return new OrganizationDashboardResponse(
            org.getId(),
            org.getName(),
            org.getStatus(),
            totalUsers,
            activeUsers,
            inactiveUsers,
            pendingInvitations,
            totalDepartments,
            activeDepartments,
            usersByDepartment,
            usersByRole
        );
    }

    private void assertSameOrganization(UUID targetOrganizationId, UUID currentOrganizationId) {
        if (!targetOrganizationId.equals(currentOrganizationId)) {
            throw new AccessDeniedException("You do not have permission to access another organization");
        }
    }

    private String resolveSlugForCreate(String requestedSlug, String organizationName) {
        if (requestedSlug != null) {
            if (organizationRepository.existsBySlugIgnoreCase(requestedSlug)) {
                throw new ConflictException("An organization with slug '" + requestedSlug + "' already exists");
            }
            return requestedSlug;
        }
        String base = SlugUtils.toSlugBase(organizationName, "org", 80);
        if (!organizationRepository.existsBySlugIgnoreCase(base)) {
            return base;
        }
        return base + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private OrganizationResponse buildResponse(Organization org) {
        long userCount = userRepository.countByOrganizationId(org.getId());
        long deptCount = departmentRepository.countByOrganizationId(org.getId());
        return toResponse(org, userCount, deptCount);
    }

    private static OrganizationResponse toResponse(Organization org, long totalUsers, long totalDepartments) {
        return new OrganizationResponse(
            org.getId(),
            org.getName(),
            org.getSlug(),
            org.getDescription(),
            org.getContactEmail(),
            org.getContactPhone(),
            org.getIndustry(),
            org.getStatus(),
            totalUsers,
            totalDepartments,
            org.getCreatedAt(),
            org.getUpdatedAt()
        );
    }
}
