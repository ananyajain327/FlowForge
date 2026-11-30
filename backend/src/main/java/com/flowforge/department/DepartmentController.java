package com.flowforge.department;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.response.PageResponse;
import com.flowforge.department.dto.CreateDepartmentRequest;
import com.flowforge.department.dto.DepartmentResponse;
import com.flowforge.department.dto.DepartmentStatsResponse;
import com.flowforge.department.dto.UpdateDepartmentRequest;
import com.flowforge.department.dto.UpdateDepartmentStatusRequest;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.user.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/departments")
@RequiredArgsConstructor
@Tag(name = "Departments", description = "Tenant-isolated department management endpoints")
public class DepartmentController {

    private final DepartmentService departmentService;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a department within the current organization (ADMIN only)")
    public ResponseEntity<ApiResponse<DepartmentResponse>> createDepartment(
        @Valid @RequestBody CreateDepartmentRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        DepartmentResponse created = departmentService.createDepartment(principal.getOrganizationId(), request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Department created successfully", created));
    }

    @GetMapping
    @Operation(summary = "List departments in the current organization with search, status filter, and pagination")
    public ResponseEntity<ApiResponse<PageResponse<DepartmentResponse>>> listDepartments(
        @RequestParam(required = false) String search,
        @RequestParam(required = false) DepartmentStatus status,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "name") String sortBy,
        @RequestParam(defaultValue = "asc") String sortDir,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Departments fetched successfully",
                departmentService.listDepartments(
                    principal.getOrganizationId(), search, status, page, size, sortBy, sortDir
                )
            )
        );
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get department details by ID within the current organization")
    public ResponseEntity<ApiResponse<DepartmentResponse>> getDepartment(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Department fetched successfully",
                departmentService.getDepartment(principal.getOrganizationId(), id)
            )
        );
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "Update department details (ADMIN or assigned department MANAGER)")
    public ResponseEntity<ApiResponse<DepartmentResponse>> updateDepartment(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateDepartmentRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Department updated successfully",
                departmentService.updateDepartment(principal, id, request)
            )
        );
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Activate or deactivate a department (ADMIN only)")
    public ResponseEntity<ApiResponse<DepartmentResponse>> updateDepartmentStatus(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateDepartmentStatusRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Department status updated successfully",
                departmentService.updateDepartmentStatus(principal.getOrganizationId(), id, request)
            )
        );
    }

    @GetMapping("/{id}/users")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "List users assigned to a department (ADMIN or permitted department MANAGER)")
    public ResponseEntity<ApiResponse<List<UserResponse>>> listDepartmentUsers(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Department users fetched successfully",
                departmentService.listDepartmentUsers(principal, id)
            )
        );
    }

    @GetMapping("/{id}/stats")
    @Operation(summary = "Get department membership summary statistics")
    public ResponseEntity<ApiResponse<DepartmentStatsResponse>> getDepartmentStats(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Department stats fetched successfully",
                departmentService.getDepartmentStats(principal.getOrganizationId(), id)
            )
        );
    }
}
