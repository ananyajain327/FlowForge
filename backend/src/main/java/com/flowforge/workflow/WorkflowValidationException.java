package com.flowforge.workflow;

import com.flowforge.workflow.dto.WorkflowValidationResponse;
import lombok.Getter;

@Getter
public class WorkflowValidationException extends RuntimeException {

    private final WorkflowValidationResponse validation;

    public WorkflowValidationException(String message, WorkflowValidationResponse validation) {
        super(message);
        this.validation = validation;
    }
}
