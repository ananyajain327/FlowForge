package com.flowforge.invitation;

import com.flowforge.auth.dto.AuthResponse;
import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.response.PageResponse;
import com.flowforge.invitation.dto.AcceptInvitationRequest;
import com.flowforge.invitation.dto.CreateInvitationRequest;
import com.flowforge.invitation.dto.InvitationResponse;
import com.flowforge.invitation.dto.InvitationValidationResponse;
import com.flowforge.security.AuthRateLimiter;
import com.flowforge.common.util.ClientIpResolver;
import com.flowforge.security.CustomUserDetails;
import jakarta.servlet.http.HttpServletRequest;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/invitations")
@RequiredArgsConstructor
@Tag(name = "Invitations", description = "Organization user invitation creation, validation, acceptance, and revocation")
public class InvitationController {

    private final InvitationService invitationService;
    private final AuthRateLimiter authRateLimiter;
    private final ClientIpResolver clientIpResolver;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create an organization invitation (ADMIN only; returns dev preview link when mail is disabled)")
    public ResponseEntity<ApiResponse<InvitationResponse>> createInvitation(
        @Valid @RequestBody CreateInvitationRequest request,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        InvitationResponse created = invitationService.createInvitation(principal, request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Invitation created (development preview link generated)", created));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List invitations for the current organization (ADMIN only)")
    public ResponseEntity<ApiResponse<PageResponse<InvitationResponse>>> listInvitations(
        @RequestParam(required = false) String search,
        @RequestParam(required = false) InvitationStatus status,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "createdAt") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Invitations fetched successfully",
                invitationService.listInvitations(
                    principal.getOrganizationId(), search, status, page, size, sortBy, sortDir
                )
            )
        );
    }

    @GetMapping("/validate")
    @Operation(summary = "Validate an invitation token and preview target organization details (public)")
    public ResponseEntity<ApiResponse<InvitationValidationResponse>> validateInvitation(
        @RequestParam String token,
        HttpServletRequest httpRequest
    ) {
        // IP-only throttling; never use invitation token as a rate-limit key.
        authRateLimiter.checkAndAcquireIpOnly("invitation-validate", clientIpResolver.resolve(httpRequest));
        return ResponseEntity.ok(
            ApiResponse.ok("Invitation validated", invitationService.validateInvitation(token))
        );
    }

    @PostMapping("/accept")
    @Operation(summary = "Accept an organization invitation and create the invited user account (public)")
    public ResponseEntity<ApiResponse<AuthResponse>> acceptInvitation(
        @Valid @RequestBody AcceptInvitationRequest request,
        HttpServletRequest httpRequest
    ) {
        // IP-only throttling; never use invitation token as a rate-limit key or log it.
        authRateLimiter.checkAndAcquireIpOnly("invitation-accept", clientIpResolver.resolve(httpRequest));
        AuthResponse response = invitationService.acceptInvitation(request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Invitation accepted and account created", response));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Revoke a pending invitation (ADMIN only)")
    public ResponseEntity<ApiResponse<InvitationResponse>> revokeInvitation(
        @PathVariable UUID id,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(
                "Invitation revoked successfully",
                invitationService.revokeInvitation(principal.getOrganizationId(), id)
            )
        );
    }
}
