package com.flowforge.invitation.dto;

import com.flowforge.user.RoleName;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Locale;
import java.util.UUID;

public record CreateInvitationRequest(
    @NotBlank(message = "Email is required")
    @Email(message = "Please provide a valid email address")
    @Size(max = 190, message = "Email must not exceed 190 characters")
    String email,

    UUID departmentId,

    @NotNull(message = "Assigned role is required")
    RoleName role
) {
    public CreateInvitationRequest {
        email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
