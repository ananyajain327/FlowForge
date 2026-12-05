package com.flowforge.department;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ConflictException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.response.PageResponse;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.common.util.SlugUtils;
import com.flowforge.department.dto.CreateDepartmentRequest;
import com.flowforge.department.dto.DepartmentResponse;
import com.flowforge.department.dto.DepartmentStatsResponse;
import com.flowforge.department.dto.UpdateDepartmentRequest;
import com.flowforge.department.dto.UpdateDepartmentStatusRequest;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.user.RoleName;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.user.dto.UserResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DepartmentService {

    private static final Map<String, String> ALLOWED_SORT_FIELDS = Map.of(
        "name", "name",
        "code", "code",
        "status", "status",
        "createdAt", "createdAt",
        "updatedAt", "updatedAt"
    );

    private final DepartmentRepository departmentRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public DepartmentResponse createDepartment(UUID organizationId, CreateDepartmentRequest request) {
        if (departmentRepository.existsByOrganizationIdAndNameIgnoreCase(organizationId, request.name())) {
            throw new ConflictException("A department named '" + request.name() + "' already exists in this organization");
        }

        String code = resolveCodeForCreate(organizationId, request.code(), request.name());
        User manager = resolveManager(organizationId, request.managerUserId());

        Organization organization = organizationRepository.findById(NullSafe.uuid(organizationId))
            .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        Department department = new Department();
        department.setOrganization(organization);
        department.setName(request.name());
        department.setCode(code);
        department.setDescription(request.description());
        department.setManager(manager);
        department.setStatus(DepartmentStatus.ACTIVE);

        Department saved = departmentRepository.save(department);
        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(organizationId)
            .departmentId(saved.getId())
            .departmentName(saved.getName())
            .action("DEPARTMENT_CREATED")
            .entityType("DEPARTMENT")
            .entityId(saved.getId().toString())
            .entityDisplay(saved.getName())
            .outcome(AuditOutcome.SUCCESS)
            .newState("code=" + saved.getCode() + ",status=" + saved.getStatus())
            .build());
        log.info("Created department id={} name={} orgId={}", saved.getId(), saved.getName(), organizationId);
        return toResponse(saved, 0L);
    }

    @Transactional(readOnly = true)
    public PageResponse<DepartmentResponse> listDepartments(
        UUID organizationId,
        String search,
        DepartmentStatus status,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "name", Sort.Direction.ASC
        );
        String normalizedSearch = PaginationUtils.normalizeSearch(search);

        Page<Department> deptPage = departmentRepository.searchDepartments(
            organizationId, status, normalizedSearch, pageable
        );

        Map<UUID, Long> userCounts = loadDepartmentUserCounts(organizationId);
        Page<DepartmentResponse> responsePage = deptPage.map(dept ->
            toResponse(dept, userCounts.getOrDefault(dept.getId(), 0L))
        );
        return PageResponse.from(responsePage);
    }

    @Transactional(readOnly = true)
    public DepartmentResponse getDepartment(UUID organizationId, UUID departmentId) {
        Department department = findDepartmentInOrg(organizationId, departmentId);
        long userCount = userRepository.countByOrganizationIdAndDepartmentId(organizationId, departmentId);
        return toResponse(department, userCount);
    }

    @Transactional
    public DepartmentResponse updateDepartment(
        CustomUserDetails principal,
        UUID departmentId,
        UpdateDepartmentRequest request
    ) {
        UUID organizationId = principal.getOrganizationId();
        Department department = findDepartmentInOrg(organizationId, departmentId);

        boolean isAdmin = principal.getRoleNames().contains(RoleName.ADMIN.name());
        if (!isAdmin) {
            boolean isAssignedManager = department.getManager() != null
                && department.getManager().getId().equals(principal.getId());
            if (!isAssignedManager) {
                throw new AccessDeniedException("You do not have permission to modify this department");
            }
            UUID currentManagerId = department.getManager() != null ? department.getManager().getId() : null;
            if (!Objects.equals(request.managerUserId(), currentManagerId)) {
                throw new AccessDeniedException("Only organization administrators can reassign department managers");
            }
        }

        if (departmentRepository.existsByOrganizationIdAndNameIgnoreCaseAndIdNot(
            organizationId, request.name(), departmentId
        )) {
            throw new ConflictException("A department named '" + request.name() + "' already exists in this organization");
        }

        if (request.code() != null) {
            if (departmentRepository.existsByOrganizationIdAndCodeIgnoreCaseAndIdNot(
                organizationId, request.code(), departmentId
            )) {
                throw new ConflictException("A department with code '" + request.code() + "' already exists in this organization");
            }
            department.setCode(request.code());
        }

        department.setName(request.name());
        department.setDescription(request.description());

        if (isAdmin) {
            department.setManager(resolveManager(organizationId, request.managerUserId()));
        }

        Department saved = departmentRepository.save(department);
        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(organizationId)
            .actorUserId(principal.getId())
            .actorName(principal.getUsername())
            .actorRole(principal.getAuthorities().toString())
            .departmentId(saved.getId())
            .departmentName(saved.getName())
            .action("DEPARTMENT_UPDATED")
            .entityType("DEPARTMENT")
            .entityId(saved.getId().toString())
            .entityDisplay(saved.getName())
            .outcome(AuditOutcome.SUCCESS)
            .newState("code=" + saved.getCode())
            .build());
        long userCount = userRepository.countByOrganizationIdAndDepartmentId(organizationId, departmentId);
        log.info("Updated department id={} orgId={} by userId={}", departmentId, organizationId, principal.getId());
        return toResponse(saved, userCount);
    }

    @Transactional
    public DepartmentResponse updateDepartmentStatus(
        UUID organizationId,
        UUID departmentId,
        UpdateDepartmentStatusRequest request
    ) {
        Department department = findDepartmentInOrg(organizationId, departmentId);
        DepartmentStatus prevStatus = department.getStatus();
        department.setStatus(request.status());
        Department saved = departmentRepository.save(department);
        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(organizationId)
            .departmentId(saved.getId())
            .departmentName(saved.getName())
            .action("DEPARTMENT_STATUS_CHANGED")
            .entityType("DEPARTMENT")
            .entityId(saved.getId().toString())
            .entityDisplay(saved.getName())
            .outcome(AuditOutcome.SUCCESS)
            .previousState(prevStatus != null ? prevStatus.name() : null)
            .newState(saved.getStatus().name())
            .build());
        long userCount = userRepository.countByOrganizationIdAndDepartmentId(organizationId, departmentId);
        log.info("Updated department status id={} status={} orgId={}", departmentId, request.status(), organizationId);
        return toResponse(saved, userCount);
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listDepartmentUsers(CustomUserDetails principal, UUID departmentId) {
        UUID organizationId = principal.getOrganizationId();
        Department department = findDepartmentInOrg(organizationId, departmentId);

        boolean isAdmin = principal.getRoleNames().contains(RoleName.ADMIN.name());
        if (!isAdmin) {
            boolean managesDepartment = department.getManager() != null
                && department.getManager().getId().equals(principal.getId());
            boolean belongsToDepartment = principal.getDepartmentId() != null
                && principal.getDepartmentId().equals(departmentId);
            if (!managesDepartment && !belongsToDepartment) {
                throw new AccessDeniedException("You do not have permission to view users in this department");
            }
        }

        return userRepository.findByOrganizationIdAndDepartmentIdWithDetails(organizationId, departmentId)
            .stream()
            .map(UserResponse::from)
            .toList();
    }

    @Transactional(readOnly = true)
    public DepartmentStatsResponse getDepartmentStats(UUID organizationId, UUID departmentId) {
        Department department = findDepartmentInOrg(organizationId, departmentId);
        long totalUsers = userRepository.countByOrganizationIdAndDepartmentId(organizationId, departmentId);
        long activeUsers = userRepository.countByOrganizationIdAndDepartmentIdAndActive(
            organizationId, departmentId, true
        );
        long inactiveUsers = Math.max(0L, totalUsers - activeUsers);

        return new DepartmentStatsResponse(
            department.getId(),
            department.getName(),
            department.getCode(),
            department.getStatus(),
            department.getManager() != null ? department.getManager().getId() : null,
            department.getManager() != null ? department.getManager().getFullName() : null,
            totalUsers,
            activeUsers,
            inactiveUsers
        );
    }

    private Department findDepartmentInOrg(UUID organizationId, UUID departmentId) {
        return departmentRepository.findByIdAndOrganizationId(departmentId, organizationId)
            .orElseThrow(() -> new ResourceNotFoundException("Department not found"));
    }

    private String resolveCodeForCreate(UUID organizationId, String requestedCode, String name) {
        if (requestedCode != null) {
            if (departmentRepository.existsByOrganizationIdAndCodeIgnoreCase(organizationId, requestedCode)) {
                throw new ConflictException("A department with code '" + requestedCode + "' already exists in this organization");
            }
            return requestedCode;
        }
        String base = SlugUtils.toCodeBase(name, "DEPT", 40);
        if (!departmentRepository.existsByOrganizationIdAndCodeIgnoreCase(organizationId, base)) {
            return base;
        }
        return base + "_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private User resolveManager(UUID organizationId, UUID managerUserId) {
        if (managerUserId == null) {
            return null;
        }
        User manager = userRepository.findByIdAndOrganizationIdWithDetails(managerUserId, organizationId)
            .orElseThrow(() -> new ResourceNotFoundException("Selected department manager was not found in your organization"));
        if (!manager.isActive()) {
            throw new BadRequestException("Inactive users cannot be assigned as department manager");
        }
        return manager;
    }

    private Map<UUID, Long> loadDepartmentUserCounts(UUID organizationId) {
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : userRepository.countUsersGroupedByDepartmentId(organizationId)) {
            UUID deptId = (UUID) row[0];
            long count = ((Number) row[1]).longValue();
            counts.put(deptId, count);
        }
        return counts;
    }

    private static DepartmentResponse toResponse(Department department, long userCount) {
        User manager = department.getManager();
        return new DepartmentResponse(
            department.getId(),
            department.getOrganization().getId(),
            department.getName(),
            department.getCode(),
            department.getDescription(),
            manager != null ? manager.getId() : null,
            manager != null ? manager.getFullName() : null,
            manager != null ? manager.getEmail() : null,
            department.getStatus(),
            userCount,
            department.getCreatedAt(),
            department.getUpdatedAt()
        );
    }
}
