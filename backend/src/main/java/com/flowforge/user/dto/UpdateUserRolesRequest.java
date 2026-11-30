package com.flowforge.user.dto;

import com.flowforge.user.RoleName;
import jakarta.validation.constraints.NotEmpty;

import java.util.Set;

public record UpdateUserRolesRequest(
    @NotEmpty(message = "At least one role must be assigned")
    Set<RoleName> roles
) {
}
