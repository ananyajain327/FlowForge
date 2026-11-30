package com.flowforge.workflow.dto;

import java.util.List;

public record WorkflowDashboardResponse(
    long totalWorkflows,
    long publishedWorkflows,
    long draftWorkflows,
    long archivedWorkflows,
    List<String> categories,
    List<WorkflowSummaryResponse> recentlyUpdated
) {
}
