package com.flowforge.invitation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AcceptInvitationRequest(
    @NotBlank(message = "Invitation token is required")
    String token,

    @NotBlank(message = "Full name is required")
    @Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
    String fullName,

    @NotBlank(message = "Password is required")
    @Size(min = 8, max = 100, message = "Password must be between 8 and 100 characters")
    @Pattern(
        regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).+$",
        message = "Password must include at least one uppercase letter, one lowercase letter, and one digit"
    )
    String password,

    @NotBlank(message = "Confirm password is required")
    String confirmPassword
) {
    public AcceptInvitationRequest {
        token = token == null ? null : token.trim();
        fullName = fullName == null ? null : fullName.trim();
    }
}
