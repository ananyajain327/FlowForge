package com.flowforge.notification.controller;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.notification.dto.EmailDeliveryJobResponse;
import com.flowforge.notification.dto.EmailDeliverySummaryResponse;
import com.flowforge.notification.email.EmailDeliveryService;
import com.flowforge.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/email-delivery")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class EmailDeliveryAdminController {

    private final EmailDeliveryService emailDeliveryService;

    @GetMapping("/status")
    public ResponseEntity<ApiResponse<EmailDeliverySummaryResponse>> getStatus(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Email delivery status retrieved",
            emailDeliveryService.getStatusSummary(principal.getOrganizationId())
        ));
    }

    @GetMapping("/failed")
    public ResponseEntity<ApiResponse<Page<EmailDeliveryJobResponse>>> getFailedJobs(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, "createdAt", "desc", Map.of("createdAt", "createdAt"), "createdAt", Sort.Direction.DESC
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "Failed email delivery jobs retrieved",
            emailDeliveryService.getFailedJobs(principal.getOrganizationId(), pageable)
        ));
    }

    @PostMapping("/{id}/retry")
    public ResponseEntity<ApiResponse<EmailDeliveryJobResponse>> retryJob(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Email delivery job queued for retry",
            emailDeliveryService.retryJob(id, principal.getOrganizationId())
        ));
    }
}
