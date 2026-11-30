package com.flowforge.sla.controller;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.response.PageResponse;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.sla.dto.SlaPolicyRequest;
import com.flowforge.sla.dto.SlaPolicyResponse;
import com.flowforge.sla.dto.UpdateSlaPolicyStatusRequest;
import com.flowforge.sla.service.SlaPolicyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/sla/policies")
@RequiredArgsConstructor
@Tag(name = "SLA Policies", description = "Configure step/workflow SLA durations, warning thresholds, and escalation rules")
public class SlaPolicyController {

    private final SlaPolicyService policyService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "List SLA policies in the organization")
    public ResponseEntity<ApiResponse<PageResponse<SlaPolicyResponse>>> listPolicies(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) Boolean active,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(required = false) String search,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "updatedAt") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "SLA policies fetched successfully",
            policyService.listPolicies(principal, active, workflowId, search, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "Get SLA policy details")
    public ResponseEntity<ApiResponse<SlaPolicyResponse>> getPolicy(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("SLA policy fetched successfully", policyService.getPolicy(principal, id)));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a new SLA policy (ADMIN only)")
    public ResponseEntity<ApiResponse<SlaPolicyResponse>> createPolicy(
        @Valid @RequestBody SlaPolicyRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("SLA policy created successfully", policyService.createPolicy(principal, request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update an SLA policy (ADMIN only)")
    public ResponseEntity<ApiResponse<SlaPolicyResponse>> updatePolicy(
        @PathVariable UUID id,
        @Valid @RequestBody SlaPolicyRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("SLA policy updated successfully", policyService.updatePolicy(principal, id, request))
        );
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Enable or disable an SLA policy (ADMIN only)")
    public ResponseEntity<ApiResponse<SlaPolicyResponse>> updateStatus(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateSlaPolicyStatusRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("SLA policy status updated", policyService.updateStatus(principal, id, request.active()))
        );
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Delete an SLA policy (ADMIN only)")
    public ResponseEntity<ApiResponse<Void>> deletePolicy(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        policyService.deletePolicy(principal, id);
        return ResponseEntity.ok(ApiResponse.ok("SLA policy deleted successfully", null));
    }
}
