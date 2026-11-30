package com.flowforge.user;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.response.PageResponse;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.user.dto.AssignUserDepartmentRequest;
import com.flowforge.user.dto.UpdateUserRequest;
import com.flowforge.user.dto.UpdateUserRolesRequest;
import com.flowforge.user.dto.UpdateUserStatusRequest;
import com.flowforge.user.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/users")
@RequiredArgsConstructor
@Tag(name = "User Management", description = "Tenant-isolated organization user administration endpoints")
public class UserManagementController {

    private final UserManagementService userManagementService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "List organization users with search, role/department/status filters, and pagination")
    public ResponseEntity<ApiResponse<PageResponse<UserResponse>>> listUsers(
        @RequestParam(required = false) String search,
        @RequestParam(required = false) RoleName role,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) Boolean active,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "fullName") String sortBy,
        @RequestParam(defaultValue = "asc") String sortDir,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Users fetched successfully",
                userManagementService.listUsers(
                    principal, search, role, departmentId, status, active, page, size, sortBy, sortDir
                )
            )
        );
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "View an individual user profile within permitted scope")
    public ResponseEntity<ApiResponse<UserResponse>> getUser(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("User fetched successfully", userManagementService.getUser(principal, id))
        );
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update user profile details (ADMIN only)")
    public ResponseEntity<ApiResponse<UserResponse>> updateUser(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateUserRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "User updated successfully",
                userManagementService.updateUser(principal.getOrganizationId(), id, request)
            )
        );
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Activate or deactivate a user account (ADMIN only)")
    public ResponseEntity<ApiResponse<UserResponse>> updateUserStatus(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateUserStatusRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "User status updated successfully",
                userManagementService.updateUserStatus(principal, id, request)
            )
        );
    }

    @PatchMapping("/{id}/department")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Assign or clear a user's department (ADMIN only)")
    public ResponseEntity<ApiResponse<UserResponse>> assignDepartment(
        @PathVariable UUID id,
        @Valid @RequestBody AssignUserDepartmentRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "User department updated successfully",
                userManagementService.assignDepartment(principal.getOrganizationId(), id, request)
            )
        );
    }

    @PatchMapping("/{id}/roles")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Assign roles to a user (ADMIN only, self-role modification prohibited)")
    public ResponseEntity<ApiResponse<UserResponse>> updateUserRoles(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateUserRolesRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "User roles updated successfully",
                userManagementService.updateUserRoles(principal, id, request)
            )
        );
    }
}
