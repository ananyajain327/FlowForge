package com.flowforge.invitation.dto;

import com.flowforge.invitation.InvitationStatus;

import java.time.Instant;
import java.util.UUID;

public record InvitationResponse(
    UUID id,
    String email,
    UUID organizationId,
    String organizationName,
    UUID departmentId,
    String departmentName,
    String role,
    InvitationStatus status,
    UUID invitedByUserId,
    String invitedByName,
    Instant expiresAt,
    Instant acceptedAt,
    Instant createdAt,
    String deliveryMode,
    String devInvitationLink,
    String devInvitationToken
) {
}
