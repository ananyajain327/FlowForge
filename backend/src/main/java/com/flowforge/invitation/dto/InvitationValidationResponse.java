package com.flowforge.invitation.dto;

import com.flowforge.invitation.InvitationStatus;

import java.time.Instant;
import java.util.UUID;

public record InvitationValidationResponse(
    boolean valid,
    InvitationStatus status,
    String email,
    UUID organizationId,
    String organizationName,
    UUID departmentId,
    String departmentName,
    String role,
    Instant expiresAt,
    String message
) {
}
