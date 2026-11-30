package com.flowforge.organization;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.organization.dto.CreateOrganizationRequest;
import com.flowforge.organization.dto.OrganizationDashboardResponse;
import com.flowforge.organization.dto.OrganizationResponse;
import com.flowforge.organization.dto.UpdateOrganizationRequest;
import com.flowforge.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/organizations")
@RequiredArgsConstructor
@Tag(name = "Organizations", description = "Organization profile, settings, and admin dashboard metrics")
public class OrganizationController {

    private final OrganizationService organizationService;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a new organization (ADMIN only)")
    public ResponseEntity<ApiResponse<OrganizationResponse>> createOrganization(
        @Valid @RequestBody CreateOrganizationRequest request
    ) {
        OrganizationResponse created = organizationService.createOrganization(request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Organization created successfully", created));
    }

    @GetMapping("/me")
    @Operation(summary = "Get the current authenticated user's organization")
    public ResponseEntity<ApiResponse<OrganizationResponse>> getMyOrganization(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Organization fetched successfully", organizationService.getMyOrganization(principal.getOrganizationId()))
        );
    }

    @GetMapping("/me/dashboard")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Get real-time organization dashboard summary (ADMIN only)")
    public ResponseEntity<ApiResponse<OrganizationDashboardResponse>> getMyOrganizationDashboard(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Organization dashboard fetched successfully",
                organizationService.getDashboardSummary(principal.getOrganizationId())
            )
        );
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get organization details by ID (tenant-isolated)")
    public ResponseEntity<ApiResponse<OrganizationResponse>> getOrganizationById(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Organization fetched successfully",
                organizationService.getOrganizationById(id, principal.getOrganizationId())
            )
        );
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update organization profile and settings (ADMIN only, tenant-isolated)")
    public ResponseEntity<ApiResponse<OrganizationResponse>> updateOrganization(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateOrganizationRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Organization updated successfully",
                organizationService.updateOrganization(id, principal.getOrganizationId(), request)
            )
        );
    }
}
