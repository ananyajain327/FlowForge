package com.flowforge.audit.controller;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.audit.dto.AuditIntegrityReport;
import com.flowforge.audit.dto.AuditLogResponse;
import com.flowforge.audit.dto.AuditStatisticsResponse;
import com.flowforge.audit.service.AuditService;
import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.security.CustomUserDetails;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/audit-logs")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AuditLogController {

    private static final Map<String, String> ALLOWED_SORT_FIELDS = Map.of(
        "createdAt", "createdAt",
        "sequenceNumber", "sequenceNumber",
        "action", "action",
        "entityType", "entityType",
        "outcome", "outcome"
    );

    private final AuditService auditService;

    @GetMapping
    public ResponseEntity<ApiResponse<Page<AuditLogResponse>>> listAuditLogs(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) UUID actorUserId,
        @RequestParam(required = false) String action,
        @RequestParam(required = false) String entityType,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) AuditOutcome outcome,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
        @RequestParam(required = false) String search,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "createdAt") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir
    ) {
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "createdAt", Sort.Direction.DESC
        );
        Page<AuditLogResponse> result = auditService.searchAuditLogs(
            principal.getOrganizationId(),
            actorUserId,
            action,
            entityType,
            departmentId,
            outcome,
            from,
            to,
            PaginationUtils.normalizeSearch(search),
            pageable
        );
        return ResponseEntity.ok(ApiResponse.ok("Audit logs retrieved", result));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<AuditLogResponse>> getAuditLog(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Audit log retrieved",
            auditService.getAuditLog(id, principal.getOrganizationId())
        ));
    }

    @GetMapping("/statistics")
    public ResponseEntity<ApiResponse<AuditStatisticsResponse>> getStatistics(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Audit statistics retrieved",
            auditService.getStatistics(principal.getOrganizationId())
        ));
    }

    @GetMapping("/verify-integrity")
    public ResponseEntity<ApiResponse<AuditIntegrityReport>> verifyIntegrity(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Audit integrity check completed",
            auditService.verifyChain(principal.getOrganizationId())
        ));
    }

    @GetMapping(value = "/export", produces = "text/csv")
    public void exportCsv(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) UUID actorUserId,
        @RequestParam(required = false) String action,
        @RequestParam(required = false) String entityType,
        @RequestParam(required = false) UUID departmentId,
        @RequestParam(required = false) AuditOutcome outcome,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
        @RequestParam(required = false) String search,
        HttpServletResponse response
    ) throws IOException {
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"flowforge-audit-logs.csv\"");
        try (BufferedWriter writer = new BufferedWriter(
            new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8)
        )) {
            auditService.streamCsvExport(
                writer,
                principal.getOrganizationId(),
                actorUserId,
                action,
                entityType,
                departmentId,
                outcome,
                from,
                to,
                PaginationUtils.normalizeSearch(search)
            );
        }
    }
}
