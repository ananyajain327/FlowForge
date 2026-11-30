package com.flowforge.department.dto;

import com.flowforge.department.DepartmentStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateDepartmentStatusRequest(
    @NotNull(message = "Department status is required")
    DepartmentStatus status
) {
}
