package com.flowforge.user;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.response.PageResponse;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.user.dto.AssignUserDepartmentRequest;
import com.flowforge.user.dto.UpdateUserRequest;
import com.flowforge.user.dto.UpdateUserRolesRequest;
import com.flowforge.user.dto.UpdateUserStatusRequest;
import com.flowforge.user.dto.UserResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.lang.NonNull;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserManagementService {

    private static final Map<String, String> ALLOWED_SORT_FIELDS = Map.of(
        "fullName", "fullName",
        "email", "email",
        "active", "active",
        "createdAt", "createdAt",
        "updatedAt", "updatedAt"
    );

    private static final List<UUID> NON_EMPTY_SENTINEL = List.of(new UUID(0L, 0L));

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final DepartmentRepository departmentRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> listUsers(
        CustomUserDetails principal,
        String search,
        RoleName role,
        UUID departmentId,
        String status,
        Boolean active,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        UUID organizationId = principal.getOrganizationId();
        Boolean resolvedActive = resolveActiveFilter(active, status);
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "fullName", Sort.Direction.ASC
        );
        String normalizedSearch = PaginationUtils.normalizeSearch(search);

        boolean isAdmin = isAdmin(principal);
        boolean restrictDepartments = !isAdmin;
        Collection<UUID> allowedDepartments = NON_EMPTY_SENTINEL;

        if (restrictDepartments) {
            Set<UUID> managerDepartmentIds = resolvePermittedDepartmentIds(principal);
            if (departmentId != null && !managerDepartmentIds.contains(departmentId)) {
                throw new AccessDeniedException("You do not have permission to view users in this department");
            }
            if (managerDepartmentIds.isEmpty()) {
                return PageResponse.from(Page.empty(NullSafe.pageable(pageable)));
            }
            allowedDepartments = managerDepartmentIds;
        }

        Page<UUID> idPage = userRepository.findFilteredUserIds(
            organizationId,
            resolvedActive,
            departmentId,
            restrictDepartments,
            allowedDepartments,
            role,
            normalizedSearch,
            pageable
        );

        if (idPage.isEmpty()) {
            return PageResponse.from(Page.empty(NullSafe.pageable(pageable)));
        }

        List<User> loadedUsers = userRepository.findAllByIdInWithDetails(idPage.getContent());
        Map<UUID, User> usersById = new HashMap<>();
        for (User u : loadedUsers) {
            usersById.put(u.getId(), u);
        }

        List<UserResponse> orderedItems = idPage.getContent().stream()
            .map(usersById::get)
            .filter(u -> u != null)
            .map(UserResponse::from)
            .toList();

        Page<UserResponse> responsePage = new PageImpl<>(
            nonNullUsers(orderedItems),
            NullSafe.pageable(pageable),
            idPage.getTotalElements()
        );
        return PageResponse.from(responsePage);
    }

    @Transactional(readOnly = true)
    public UserResponse getUser(CustomUserDetails principal, UUID targetUserId) {
        UUID organizationId = principal.getOrganizationId();
        User target = findUserInOrg(organizationId, targetUserId);

        if (!isAdmin(principal) && !targetUserId.equals(principal.getId())) {
            Set<UUID> permittedDepartments = resolvePermittedDepartmentIds(principal);
            UUID targetDeptId = target.getDepartment() != null ? target.getDepartment().getId() : null;
            if (targetDeptId == null || !permittedDepartments.contains(targetDeptId)) {
                throw new AccessDeniedException("You do not have permission to view this user");
            }
        }
        return UserResponse.from(target);
    }

    @Transactional
    public UserResponse updateUser(UUID organizationId, UUID targetUserId, UpdateUserRequest request) {
        User target = findUserInOrg(organizationId, targetUserId);
        target.setFullName(request.fullName());

        if (request.departmentId() != null) {
            target.setDepartment(resolveActiveDepartment(organizationId, request.departmentId()));
        }

        User saved = userRepository.save(target);
        log.info("Updated user id={} orgId={}", saved.getId(), organizationId);
        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse updateUserStatus(
        CustomUserDetails principal,
        UUID targetUserId,
        UpdateUserStatusRequest request
    ) {
        UUID organizationId = principal.getOrganizationId();
        User target = findUserInOrg(organizationId, targetUserId);
        boolean nextActive = Boolean.TRUE.equals(request.active());

        if (!nextActive && targetUserId.equals(principal.getId())) {
            throw new BadRequestException("You cannot deactivate your own account");
        }

        if (!nextActive && target.isActive() && hasRole(target, RoleName.ADMIN)) {
            long activeAdminCount = userRepository.countActiveUsersByOrganizationIdAndRoleName(
                organizationId, RoleName.ADMIN
            );
            if (activeAdminCount <= 1) {
                throw new BadRequestException("Organization must retain at least one active ADMIN user");
            }
        }

        boolean prevActive = target.isActive();
        target.setActive(nextActive);
        User saved = userRepository.save(target);
        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(organizationId)
            .actorUserId(principal.getId())
            .actorName(principal.getUsername())
            .actorRole(principal.getAuthorities().toString())
            .action(nextActive ? "USER_ACTIVATED" : "USER_DEACTIVATED")
            .entityType("USER")
            .entityId(saved.getId().toString())
            .entityDisplay(saved.getEmail())
            .outcome(AuditOutcome.SUCCESS)
            .previousState("active=" + prevActive)
            .newState("active=" + nextActive)
            .build());
        log.info("Updated user active status targetId={} active={} orgId={} by={}",
            targetUserId, nextActive, organizationId, principal.getId());
        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse assignDepartment(
        UUID organizationId,
        UUID targetUserId,
        AssignUserDepartmentRequest request
    ) {
        User target = findUserInOrg(organizationId, targetUserId);
        Department prevDept = target.getDepartment();
        Department nextDept = request.departmentId() == null
            ? null
            : resolveActiveDepartment(organizationId, request.departmentId());
        target.setDepartment(nextDept);
        User saved = userRepository.save(target);

        if (nextDept != null && (prevDept == null || !prevDept.getId().equals(nextDept.getId()))) {
            NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
                .organizationId(organizationId)
                .recipientUserId(saved.getId())
                .recipientEmail(saved.getEmail())
                .recipientName(saved.getFullName())
                .type(NotificationType.DEPARTMENT_ADDED)
                .priority(NotificationPriority.NORMAL)
                .title("Added to department: " + nextDept.getName())
                .message("You have been assigned to department " + nextDept.getName() + ".")
                .actionUrl("/pages/profile.html")
                .dedupKey("user-dept-added:" + saved.getId() + ":" + nextDept.getId())
                .build());
        } else if (nextDept == null && prevDept != null) {
            NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
                .organizationId(organizationId)
                .recipientUserId(saved.getId())
                .recipientEmail(saved.getEmail())
                .recipientName(saved.getFullName())
                .type(NotificationType.DEPARTMENT_REMOVED)
                .priority(NotificationPriority.NORMAL)
                .title("Removed from department: " + prevDept.getName())
                .message("You have been removed from department " + prevDept.getName() + ".")
                .actionUrl("/pages/profile.html")
                .dedupKey("user-dept-removed:" + saved.getId() + ":" + prevDept.getId())
                .build());
        }

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(organizationId)
            .departmentId(nextDept != null ? nextDept.getId() : (prevDept != null ? prevDept.getId() : null))
            .departmentName(nextDept != null ? nextDept.getName() : (prevDept != null ? prevDept.getName() : null))
            .action("USER_DEPARTMENT_CHANGED")
            .entityType("USER")
            .entityId(saved.getId().toString())
            .entityDisplay(saved.getEmail())
            .outcome(AuditOutcome.SUCCESS)
            .previousState(prevDept != null ? prevDept.getName() : "NONE")
            .newState(nextDept != null ? nextDept.getName() : "NONE")
            .build());

        log.info("Assigned department={} to userId={} orgId={}",
            request.departmentId(), targetUserId, organizationId);
        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse updateUserRoles(
        CustomUserDetails principal,
        UUID targetUserId,
        UpdateUserRolesRequest request
    ) {
        if (targetUserId.equals(principal.getId())) {
            throw new AccessDeniedException("You cannot modify your own assigned roles");
        }

        UUID organizationId = principal.getOrganizationId();
        User target = findUserInOrg(organizationId, targetUserId);

        boolean currentlyAdmin = hasRole(target, RoleName.ADMIN);
        boolean willRemainAdmin = request.roles().contains(RoleName.ADMIN);
        if (currentlyAdmin && !willRemainAdmin && target.isActive()) {
            long activeAdminCount = userRepository.countActiveUsersByOrganizationIdAndRoleName(
                organizationId, RoleName.ADMIN
            );
            if (activeAdminCount <= 1) {
                throw new BadRequestException("Organization must retain at least one active ADMIN user");
            }
        }

        Set<Role> resolvedRoles = new LinkedHashSet<>();
        for (RoleName roleName : request.roles()) {
            Role role = roleRepository.findByName(roleName)
                .orElseThrow(() -> new BadRequestException("Role not found: " + roleName));
            resolvedRoles.add(role);
        }

        String prevRoles = target.getRoles().stream().map(r -> r.getName().name()).sorted().toList().toString();
        target.getRoles().clear();
        target.getRoles().addAll(resolvedRoles);

        User saved = userRepository.save(target);
        String nextRoles = saved.getRoles().stream().map(r -> r.getName().name()).sorted().toList().toString();
        String roleChangeFingerprint = sha256Hex(prevRoles + "->" + nextRoles);

        NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
            .organizationId(organizationId)
            .recipientUserId(saved.getId())
            .recipientEmail(saved.getEmail())
            .recipientName(saved.getFullName())
            .type(NotificationType.USER_ROLE_CHANGED)
            .priority(NotificationPriority.HIGH)
            .title("Your FlowForge roles were updated")
            .message("Your assigned roles have been updated to " + nextRoles + ".")
            .actionUrl("/pages/profile.html")
            .dedupKey("user-roles:" + saved.getId() + ":" + roleChangeFingerprint)
            .sendEmail(true)
            .build());

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(organizationId)
            .actorUserId(principal.getId())
            .actorName(principal.getUsername())
            .actorRole(principal.getAuthorities().toString())
            .action("USER_ROLE_CHANGED")
            .entityType("USER")
            .entityId(saved.getId().toString())
            .entityDisplay(saved.getEmail())
            .outcome(AuditOutcome.SUCCESS)
            .previousState(prevRoles)
            .newState(nextRoles)
            .build());

        log.info("Updated roles for userId={} to {} orgId={} by={}",
            targetUserId, request.roles(), organizationId, principal.getId());
        return UserResponse.from(saved);
    }

    private User findUserInOrg(UUID organizationId, UUID targetUserId) {
        return userRepository.findByIdAndOrganizationIdWithDetails(targetUserId, organizationId)
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private Department resolveActiveDepartment(UUID organizationId, UUID departmentId) {
        Department dept = departmentRepository.findByIdAndOrganizationId(departmentId, organizationId)
            .orElseThrow(() -> new ResourceNotFoundException("Department not found in your organization"));
        if (dept.getStatus() != DepartmentStatus.ACTIVE) {
            throw new BadRequestException("Users cannot be assigned to an inactive department");
        }
        return dept;
    }

    private Set<UUID> resolvePermittedDepartmentIds(CustomUserDetails principal) {
        Set<UUID> permitted = new LinkedHashSet<>(
            departmentRepository.findIdsByOrganizationIdAndManagerId(principal.getOrganizationId(), principal.getId())
        );
        if (principal.getDepartmentId() != null) {
            permitted.add(principal.getDepartmentId());
        }
        return permitted;
    }

    private static @NonNull List<UserResponse> nonNullUsers(List<UserResponse> users) {
        if (users == null) {
            throw new IllegalArgumentException("Expected non-null user list");
        }
        return users;
    }

    private static boolean isAdmin(CustomUserDetails principal) {
        return principal.getRoleNames().contains(RoleName.ADMIN.name());
    }

    private static boolean hasRole(User user, RoleName roleName) {
        return user.getRoles().stream().anyMatch(role -> role.getName() == roleName);
    }

    private static Boolean resolveActiveFilter(Boolean active, String status) {
        if (active != null) {
            return active;
        }
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "ACTIVE", "TRUE" -> Boolean.TRUE;
            case "INACTIVE", "FALSE" -> Boolean.FALSE;
            default -> throw new BadRequestException("Invalid user status filter: " + status);
        };
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
