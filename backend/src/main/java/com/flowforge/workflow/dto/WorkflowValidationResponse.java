package com.flowforge.workflow.dto;

import java.util.List;

public record WorkflowValidationResponse(
    boolean valid,
    List<ValidationIssue> errors,
    List<ValidationIssue> warnings
) {
    public record ValidationIssue(
        String stepKey,
        String fieldKey,
        String code,
        String message
    ) {
    }
}
