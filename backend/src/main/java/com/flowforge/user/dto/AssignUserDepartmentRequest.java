package com.flowforge.user.dto;

import java.util.UUID;

public record AssignUserDepartmentRequest(
    UUID departmentId
) {
}
