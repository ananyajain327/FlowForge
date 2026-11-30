package com.flowforge.security;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Temporary Phase 3 RBAC verification endpoints used to validate role-based authorization.
 */
@RestController
@RequestMapping(AppConstants.API_V1_PREFIX)
@Tag(name = "RBAC Verification", description = "Temporary Phase 3 endpoints for verifying role-based access")
public class RbacVerificationController {

    @GetMapping("/admin/test")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "[Phase 3 Test] Verify ADMIN role access")
    public ResponseEntity<ApiResponse<Map<String, Object>>> adminTest(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("ADMIN access verified", Map.of(
            "requiredRole", "ADMIN",
            "userId", principal.getId(),
            "roles", principal.getRoleNames()
        )));
    }

    @GetMapping("/manager/test")
    @PreAuthorize("hasRole('MANAGER')")
    @Operation(summary = "[Phase 3 Test] Verify MANAGER role access")
    public ResponseEntity<ApiResponse<Map<String, Object>>> managerTest(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("MANAGER access verified", Map.of(
            "requiredRole", "MANAGER",
            "userId", principal.getId(),
            "roles", principal.getRoleNames()
        )));
    }

    @GetMapping("/approver/test")
    @PreAuthorize("hasRole('APPROVER')")
    @Operation(summary = "[Phase 3 Test] Verify APPROVER role access")
    public ResponseEntity<ApiResponse<Map<String, Object>>> approverTest(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("APPROVER access verified", Map.of(
            "requiredRole", "APPROVER",
            "userId", principal.getId(),
            "roles", principal.getRoleNames()
        )));
    }

    @GetMapping("/requester/test")
    @PreAuthorize("hasRole('REQUESTER')")
    @Operation(summary = "[Phase 3 Test] Verify REQUESTER role access")
    public ResponseEntity<ApiResponse<Map<String, Object>>> requesterTest(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("REQUESTER access verified", Map.of(
            "requiredRole", "REQUESTER",
            "userId", principal.getId(),
            "roles", principal.getRoleNames()
        )));
    }
}
