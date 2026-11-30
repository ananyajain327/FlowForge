package com.flowforge.sla.controller;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.response.PageResponse;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.sla.dto.EscalationResponse;
import com.flowforge.sla.service.SlaMonitoringService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/escalations")
@RequiredArgsConstructor
@Tag(name = "Escalations", description = "Inspect automated SLA escalations and history")
public class EscalationController {

    private final SlaMonitoringService monitoringService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "List escalations in the organization")
    public ResponseEntity<ApiResponse<PageResponse<EscalationResponse>>> listEscalations(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) Integer level,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "escalatedAt") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Escalations fetched successfully",
            monitoringService.listEscalations(principal, level, workflowId, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "List escalation history")
    public ResponseEntity<ApiResponse<PageResponse<EscalationResponse>>> getHistory(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) Integer level,
        @RequestParam(required = false) UUID workflowId,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Escalation history fetched successfully",
            monitoringService.listEscalations(principal, level, workflowId, page, size, "escalatedAt", "desc")
        ));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "Get escalation record details")
    public ResponseEntity<ApiResponse<EscalationResponse>> getEscalation(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Escalation fetched successfully", monitoringService.getEscalation(principal, id))
        );
    }
}
