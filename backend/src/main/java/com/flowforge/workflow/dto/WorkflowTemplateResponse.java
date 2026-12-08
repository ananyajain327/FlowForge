package com.flowforge.workflow.dto;

import java.util.List;
import java.util.UUID;

public record WorkflowTemplateResponse(
    UUID id,
    String code,
    String name,
    String description,
    String category,
    int stepCount,
    int formFieldCount,
    UUID organizationId,
    boolean publicTemplate,
    List<String> tags,
    WorkflowRequest definition
) {
}
