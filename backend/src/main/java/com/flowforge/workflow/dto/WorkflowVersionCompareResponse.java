package com.flowforge.workflow.dto;

import java.util.List;
import java.util.UUID;

public record WorkflowVersionCompareResponse(
    UUID workflowId,
    String workflowName,
    int fromVersion,
    int toVersion,
    String summary,
    List<String> stepsAdded,
    List<String> stepsRemoved,
    List<String> stepsModified,
    List<String> transitionsAdded,
    List<String> transitionsRemoved,
    List<String> fieldsAdded,
    List<String> fieldsRemoved,
    List<String> fieldsModified,
    List<String> slaChanges
) {
}
